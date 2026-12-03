/* *****************************************************************************
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 *******************************************************************************/
package org.apache.ofbiz.base.config;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.io.FilenameUtils;
import org.apache.ofbiz.base.conversion.ConversionException;
import org.apache.ofbiz.base.conversion.Converters;
import org.apache.ofbiz.base.start.Start;
import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.UtilGenerics;
import org.apache.ofbiz.base.util.cache.UtilCache;

public class DefaultConfiguration implements ConfigurationInterface {
    public static final String MODULE = DefaultConfiguration.class.getName();
    private static final UtilCache<String, ConfigurationReaderInterface> CONFIGURATION_TYPE = UtilCache.createUtilCache("base.config.type", 0, 0);
    private static final UtilCache<String, Object> CONFIG_ELEMENTS_CACHE = UtilCache.createUtilCache("base.config.elements", 0, 0);
    private final TypesafeConfigImplReader typesafeConfReader;

    private static boolean isOverrideValueOn() {
        Start start = Start.getInstance();
        return start.getConfig() != null && start.getConfig().isConfigOverloadEnable();
    }

    public DefaultConfiguration() {
        typesafeConfReader = isOverrideValueOn() ? new TypesafeConfigImplReader() : null;
    }

    public DefaultConfiguration(File configPath) {
        typesafeConfReader = isOverrideValueOn() ? new TypesafeConfigImplReader(configPath) : null;
    }

    public DefaultConfiguration(List<File> configPaths) {
        typesafeConfReader = isOverrideValueOn() ? new TypesafeConfigImplReader(configPaths) : null;
    }

    public DefaultConfiguration(List<File> configPaths, String configEnvPrefix) {
        this(configPaths, configEnvPrefix, false);
    }

    public DefaultConfiguration(List<File> configPaths, String configEnvPrefix, boolean stripPrefix) {
        typesafeConfReader = isOverrideValueOn() ? new TypesafeConfigImplReader(configPaths, configEnvPrefix, stripPrefix) : null;
    }

    @Override
    public String getValue(String resourceName, String key) {
        return getValue(resourceName, key, String.class, "");
    }

    @Override
    public String getValue(String resourceName, String key, String defaultValue) {
        return getValue(resourceName, key, String.class, defaultValue);
    }

    @Override
    public <T> T getValue(String resourceName, String key, Class<T> targetClass) {
        return getValue(resourceName, key, targetClass, null);
    }

    @Override
    public <T> T getValue(String resourceName, String key, Class<T> targetClass, T defaultValue) {
        String value = null;
        if (typesafeConfReader != null) {
            value = getValueFromOverride(resourceName, key);
        }
        if (value == null) {
            value = getRelevantReader(resourceName).getValue(key);
        }
        if (targetClass == String.class) {
            return value == null
                    ? defaultValue
                    : UtilGenerics.cast(value);
        }
        try {
            return value == null
                    ? defaultValue
                    : Converters.getConverter(String.class, targetClass).convert(value);
        } catch (ClassNotFoundException | ConversionException e) {
            Debug.logError(String.format("Try to convert the value of key %s to %s with error %s", key, targetClass, e), MODULE);
        }
        return null;
    }

    @Override
    public <T> T getValue(Map<String, Object> configObject, String key, Class<T> targetClass, T defaultValue) {
        Object value = typesafeConfReader != null
                ? typesafeConfReader.getValue(configObject, key)
                : null;
        if (targetClass == String.class) {
            return value == null ? defaultValue : UtilGenerics.cast(value);
        }
        try {
            return value == null
                    ? defaultValue
                    : Converters.getConverter(String.class, targetClass).convert(value.toString());
        } catch (ClassNotFoundException | ConversionException e) {
            Debug.logError(String.format("Try to convert the value of key %s to %s with error %s", key, targetClass, e), MODULE);
        }
        return null;
    }

    /**
     * Retrieve the value contained in {@code resourceName} at {@code key} in the override reader.
     *
     * @param resourceName the name of the resource to look in for the element (eg: 'entityengine')
     * @param key          the key associated with the value that is looked for. Can be in standard java property format or xPath.
     * @return the value contained by the key or {@code null} if it was not found
     */
    private String getValueFromOverride(String resourceName, String key) {
        return typesafeConfReader != null
                ? typesafeConfReader.getValue(resourceName, key)
                : null;
    }

    /**
     * Find the correct type of config reader implementation to use given a resource file
     *
     * @param resourceName the XML or Java properties file to read
     * @return the appropriate implementation of {@code ConfigurationReaderInterface} depending on the extension of {@code resourceName}
     */
    private ConfigurationReaderInterface getRelevantReader(String resourceName) {
        ConfigurationReaderInterface readerToUse = CONFIGURATION_TYPE.get(resourceName);
        if (readerToUse != null) {
            return readerToUse;
        }
        String ext = FilenameUtils.getExtension(resourceName);
        readerToUse = switch (ext) {
        case "xml" -> new XmlConfigurationReader(resourceName);
        default -> new PropertiesConfigurationReader(resourceName);
        };
        return CONFIGURATION_TYPE.putIfAbsentAndGet(resourceName, readerToUse);
    }

    /**
     * Empty all config cache
     */
    public void clearCache() {
        CONFIGURATION_TYPE.clear();
        CONFIG_ELEMENTS_CACHE.clear();
    }

    @Override
    public <T> T getConfigElementAsObjectOfClass(String resourceName, String xPath, Object parent, Class<T> targetClass) {
        return getRelevantReader(resourceName).findSingleElementWithClassInParent(xPath, parent, targetClass);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> List<T> getConfigElementsAsListEntriesOfClass(String resourceName, String xPath, Object parent, Class<T> targetClass) {
        String cacheKey = buildElementsCacheKey(resourceName, xPath, targetClass);
        Object cached = CONFIG_ELEMENTS_CACHE.get(cacheKey);
        return (List<T>) (cached != null
                ? cached
                : CONFIG_ELEMENTS_CACHE.putIfAbsentAndGet(cacheKey, computeConfigElementsAsList(resourceName, xPath, parent, targetClass)));
    }

    private <T> List<T> computeConfigElementsAsList(String resourceName, String xPath, Object parent, Class<T> targetClass) {
        List<T> elements = getRelevantReader(resourceName).findElementsWithTypeInParent(xPath, parent, targetClass);
        if (typesafeConfReader == null) {
            return elements;
        }
        try {
            String childElementName = (String) targetClass.getDeclaredField("ELEMENT_NAME").get(null);
            if (!typesafeConfReader.hasConfigPath(resourceName, xPath, childElementName)) {
                return elements;
            }
            Method nameGetter = targetClass.getMethod("getName");
            Method multipleSourceGetter = targetClass.getMethod("allowMultipleSources");
            Map<String, T> objectMap = new LinkedHashMap<>();
            boolean allowMultipleSources = true;
            for (T object : elements) {
                objectMap.put((String) nameGetter.invoke(object), object);
                if (object == elements.getFirst()) {
                    allowMultipleSources = (boolean) multipleSourceGetter.invoke(object);
                }
            }
            if (!allowMultipleSources) {
                return collectFromHocon(resourceName, xPath, targetClass, childElementName);
            }
            objectMap.putAll(collectMapFromHocon(resourceName, xPath, targetClass, childElementName, objectMap.keySet()));
            return new LinkedList<>(objectMap.values());
        } catch (NoSuchMethodException | InvocationTargetException | IllegalAccessException | NoSuchFieldException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> Map<String, T> getConfigElementsAsMapValuesOfClass(String resourceName, String xPath, Object parent, Class<T> targetClass) {
        String cacheKey = buildElementsCacheKey(resourceName, xPath, targetClass) + "#map";
        Object cached = CONFIG_ELEMENTS_CACHE.get(cacheKey);
        return (Map<String, T>) (cached != null
                ? cached
                : CONFIG_ELEMENTS_CACHE.putIfAbsentAndGet(cacheKey, computeConfigElementsAsMap(resourceName, xPath, parent, targetClass)));
    }

    private <T> Map<String, T> computeConfigElementsAsMap(String resourceName, String xPath, Object parent, Class<T> targetClass) {
        List<T> childList = getConfigElementsAsListEntriesOfClass(resourceName, xPath, parent, targetClass);
        Map<String, T> uniqueMap = new LinkedHashMap<>();
        try {
            Method method = targetClass.getMethod("getName");
            for (T value : childList) {
                uniqueMap.put((String) method.invoke(value), value);
            }
        } catch (IllegalAccessException | InvocationTargetException | NoSuchMethodException e) {
            throw new RuntimeException(e);
        }
        return uniqueMap;
    }

    /**
     * Creates typed objects from HOCON config maps (anonymous elements, e.g. list-type elements without naming keys).
     */
    private <T> List<T> collectFromHocon(String resourceName, String xPath, Class<T> targetClass, String childElementName) {
        List<T> objectList = new LinkedList<>();
        try {
            String childElementFieldIdName = getElementFieldIdName(targetClass);
            List<Map<String, Object>> configMaps = typesafeConfReader.getConfigElementMaps(resourceName, xPath, childElementName);
            for (Map<String, Object> configMap : configMaps) {
                Object idValue = configMap.get(childElementFieldIdName);
                String newXPath = xPath + "/" + childElementName + "[@" + childElementFieldIdName + "='" + idValue + "']";
                T tObject = UtilGenerics.cast(targetClass.getMethod("loadFromConfig", Map.class, String.class)
                        .invoke(null, configMap, newXPath));
                objectList.add(tObject);
            }
        } catch (IllegalAccessException | InvocationTargetException | NoSuchMethodException e) {
            throw new RuntimeException(e);
        }
        return objectList;
    }

    /**
     * Creates typed objects from HOCON config maps, keyed by their element name, skipping keys already present
     * in {@code existingKeys} (those come from XML and are kept as-is).
     */
    private <T> Map<String, T> collectMapFromHocon(String resourceName, String xPath, Class<T> targetClass,
                                                    String childElementName, Set<String> existingKeys) {
        Map<String, T> objectMap = new LinkedHashMap<>();
        try {
            String childElementFieldIdName = getElementFieldIdName(targetClass);
            List<Map<String, Object>> configMaps = typesafeConfReader.getConfigElementMaps(resourceName, xPath, childElementName);
            for (Map<String, Object> configMap : configMaps) {
                Map<String, Object> mutableMap = new LinkedHashMap<>(configMap);
                mutableMap.keySet().removeAll(existingKeys);
                for (Map.Entry<String, Object> entry : mutableMap.entrySet()) {
                    String configKey = entry.getKey();
                    Object currentObj = entry.getValue();
                    Map<String, Object> currentMap;
                    if (currentObj instanceof Map) {
                        currentMap = UtilGenerics.cast(currentObj);
                        if (!currentMap.containsKey(childElementFieldIdName)) {
                            currentMap.put(childElementFieldIdName, configKey);
                        }
                    } else {
                        currentMap = Map.of(childElementFieldIdName, currentObj);
                    }
                    String newXPath = xPath + "/" + childElementName + "[@" + childElementFieldIdName + "='" + configKey + "']";
                    T tObject = UtilGenerics.cast(targetClass.getMethod("loadFromConfig", Map.class, String.class)
                            .invoke(null, currentMap, newXPath));
                    objectMap.put(configKey, tObject);
                }
            }
        } catch (IllegalAccessException | InvocationTargetException | NoSuchMethodException e) {
            throw new RuntimeException(e);
        }
        return objectMap;
    }

    private static String getElementFieldIdName(Class<?> targetClass) {
        try {
            return (String) targetClass.getDeclaredField("ELEMENT_FIELD_ID_NAME").get(null);
        } catch (NoSuchFieldException | IllegalAccessException e) {
            return "name";
        }
    }

    private static String buildElementsCacheKey(String resourceName, String xPath, Class<?> targetClass) {
        return resourceName + "#" + xPath + "#" + targetClass.getName();
    }

}
