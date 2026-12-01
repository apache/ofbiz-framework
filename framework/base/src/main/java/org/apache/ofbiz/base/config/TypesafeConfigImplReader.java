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

import com.typesafe.config.Config;
import com.typesafe.config.ConfigFactory;
import com.typesafe.config.ConfigList;
import com.typesafe.config.ConfigObject;
import com.typesafe.config.ConfigUtil;
import com.typesafe.config.ConfigValue;
import com.typesafe.config.ConfigValueType;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import org.apache.ofbiz.base.conversion.ConversionException;
import org.apache.ofbiz.base.conversion.Converters;
import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.UtilGenerics;
import org.apache.ofbiz.base.util.UtilMisc;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.base.util.cache.UtilCache;

import javax.xml.xpath.XPathExpressionException;

public class TypesafeConfigImplReader implements ConfigurationReaderInterface {
    private static final String MODULE = TypesafeConfigImplReader.class.getName();
    private Config globalConfig = ConfigFactory.empty();
    private static final UtilCache<String, String> CONFIGURATION_CACHE = UtilCache.createUtilCache("base.config", 0, 0);
    private static final int MAX_PATH_LENGTH = 500;
    // Linear-time patterns: disjoint character classes and possessive quantifiers prevent catastrophic backtracking (ReDoS)
    private static final Pattern XML_ATTRIBUTE_PATTERN =
            Pattern.compile("\\[@([^\\]=]++)=([^\"'\\]]++)]", Pattern.CASE_INSENSITIVE);
    private static final Pattern NAME_LIKE_ATTRIBUTE_PATTERN =
            Pattern.compile("\\[@(name|group-name|reader-name)=", Pattern.CASE_INSENSITIVE);
    private static final Pattern LIST_INDEX_PATTERN = Pattern.compile("\\[(\\d+)]");
    private static final Pattern NUMERIC_SEGMENT_PATTERN = Pattern.compile("\\d++");
    private static final Pattern STRIP_CHARS_PATTERN = Pattern.compile("[@|,\\]]");

    public TypesafeConfigImplReader() {
        this((String) null);
    }

    public TypesafeConfigImplReader(String confOverload) {
        CONFIGURATION_CACHE.clear();
        globalConfig = UtilValidate.isNotEmpty(confOverload)
                ? ConfigFactory.load(confOverload)
                : ConfigFactory.load();
    }

    public TypesafeConfigImplReader(File confOverload) {
        CONFIGURATION_CACHE.clear();
        this.globalConfig = initGlobalConfig(List.of(confOverload));
    }

    public TypesafeConfigImplReader(List<File> confOverloads) {
        CONFIGURATION_CACHE.clear();
        this.globalConfig = initGlobalConfig(confOverloads);
    }

    /**
     * Specific initializer for Typesafe reader implementation, since its must be able to load multiple files.
     *
     * @param confFiles the list of files that will be loaded.
     */
    private static Config initGlobalConfig(List<File> confFiles) {
        Debug.logInfo("Collect available configuration", MODULE);
        List<Config> configsToLoad = UtilMisc.toList(
                ConfigFactory.systemEnvironment(),
                ConfigFactory.systemProperties());
        if (UtilValidate.isNotEmpty(confFiles)) {
            confFiles.sort(Comparator.comparing(File::getName));
            for (File confFile : confFiles) {
                configsToLoad.add(ConfigFactory.parseFile(confFile));
            }
        }
        Config localConfig = ConfigFactory.empty();
        for (Config config : configsToLoad.stream()
                .filter(Objects::nonNull)
                .toList()) {
            localConfig = localConfig.withFallback(config);
            Debug.logInfo("Loaded config element with origin: " + config.origin(), MODULE);
        }
        Debug.logInfo("Configurations loaded and merged", MODULE);
        return localConfig.resolve();
    }

    @Override
    public String getValue(String key) {
        return getValue("", key);
    }

    @Override
    public <T> List<T> findElementsWithTypeInParent(String key, Object parent, Class<T> targetClass) {
        return List.of();
    }

    @Override
    public <T> T findSingleElementWithClassInParent(String xPath, Object parent, Class<T> targetClass) {
        return null;
    }

    /**
     * Retrieve a value from the loaded typesafe configs.
     *
     * @param resourceName the name of the resource to look in for the element (eg: 'entityengine').
     * @param key          the key associated with the value that is looked for. Can be in standard java property format or xPath.
     * @return a {@code String} representation of the value at key or {@code null} if it was not found
     */
    public String getValue(String resourceName, String key) {
        String configMapKey = String.format("%s#%s", resourceName, key);
        if (CONFIGURATION_CACHE.get(configMapKey) != null) {
            return CONFIGURATION_CACHE.get(configMapKey);
        }

        String configPath = convertToConfigPath(resourceName, key);
        String value = null;
        if (configPath == null) {
            return "";
        }
        value = resolveConfigPath(configPath);
        if (value == null && !key.startsWith("/")) { // property case, escaping xml xpaths
            value = resolveConfigPath(convertToConfigPath(resourceName, '"' + key + '"'));
        }
        CONFIGURATION_CACHE.put(configMapKey, value);
        return value;
    }

    /**
     * Retrieve a typed value from the loaded typesafe configs.
     *
     * @param resourceName the name of the resource to look in for the element (eg: 'entityengine').
     * @param key          the key associated with the value that is looked for. Can be in standard java property format or xPath.
     * @param targetClass  the output class of the looked up value.
     * @return the value at key converted to {@code targetClass} or {@code null} if it was not found
     */
    public <T> T getValue(String resourceName, String key, Class<T> targetClass) {
        String value = getValue(resourceName, key);
        if (value == null) {
            return null;
        }
        if (targetClass == String.class) {
            return UtilGenerics.cast(value);
        }
        try {
            return Converters.getConverter(String.class, targetClass).convert(value);
        } catch (ClassNotFoundException | ConversionException e) {
            Debug.logError(String.format("Try to convert the value of key %s to %s with error %s", key, targetClass, e), MODULE);
            return null;
        }
    }

    /**
     * Resolve a HOCON config path segment by segment, so that xPath-like selectors keep their meaning over the
     * typesafe config tree : a numeric segment (coming from an xPath {@code [n]} index) selects the n-th entry of
     * an object or the n-th element of a list, and any other segment selects an object key or the first list
     * element named after it (coming from an xPath {@code [@name='x']} predicate).
     *
     * @param configPath the HOCON path to resolve
     * @return the {@code String} representation of the found leaf value or {@code null} if it was not found
     */
    private String resolveConfigPath(String configPath) {
        if (UtilValidate.isEmpty(configPath)) {
            return null;
        }
        ConfigValue current = globalConfig.root();
        for (String segment : ConfigUtil.splitPath(configPath)) {
            current = resolveSegment(current, segment);
            if (current == null) {
                return null;
            }
        }
        if (current.valueType() == ConfigValueType.OBJECT || current.valueType() == ConfigValueType.LIST) {
            return null;
        }
        Object unwrapped = current.unwrapped();
        return unwrapped == null ? null : unwrapped.toString().intern();
    }

    private static ConfigValue resolveSegment(ConfigValue current, String segment) {
        return switch (current.valueType()) {
        case OBJECT -> resolveObjectSegment((ConfigObject) current, segment);
        case LIST -> resolveListSegment((ConfigList) current, segment);
        default -> null;
        };
    }

    private static ConfigValue resolveObjectSegment(ConfigObject object, String segment) {
        if (object.containsKey(segment)) {
            return object.get(segment);
        }
        if (NUMERIC_SEGMENT_PATTERN.matcher(segment).matches()) {
            // xPath-like positional access ([n] converted to a numeric segment). HOCON objects have no intrinsic
            // order, so entries are taken in key order to keep the result deterministic.
            int index = Integer.parseInt(segment);
            List<ConfigValue> entries = object.keySet().stream().sorted().map(object::get).toList();
            return index >= 0 && index < entries.size() ? entries.get(index) : null;
        }
        return null;
    }

    private static ConfigValue resolveListSegment(ConfigList list, String segment) {
        if (NUMERIC_SEGMENT_PATTERN.matcher(segment).matches()) {
            int index = Integer.parseInt(segment);
            return index >= 0 && index < list.size() ? list.get(index) : null;
        }
        for (ConfigValue element : list) {
            if (element.valueType() == ConfigValueType.OBJECT) {
                ConfigValue name = ((ConfigObject) element).get("name");
                if (name != null && segment.equals(String.valueOf(name.unwrapped()))) {
                    return element;
                }
            }
        }
        return null;
    }

    /**
     * Return a value in {@code configObject} using {@code key}. Here, {@code configObject} is a Map, likely comming from
     * a typesafe config object.
     *
     * @param configObject the representation of a config loaded in the system.
     * @param key          the key that is wanted in the wanted map
     * @return a value that can be either {@code String}, {@code Number}, {@code Boolean}, {@code Map<String, Object>},
     * {@code List<Object>} or {@code null} if the value was not found.
     */
    public Object getValue(Map<String, Object> configObject, String key) {
        return configObject.get(key);
    }

    /**
     * Collects all elements of wanted type, regardless of their configuration origin or file.
     * Applies all overloads from typesafe config system.
     *
     * @param resourceName       the name of the resource to look in for the element (eg: 'entityengine').
     * @param xPath              the xPath of the elements
     * @param targetClass        the class of the wanted elements, that will be used in the return List
     * @param existingObjectList the list (if any) of already existing objects (loaded from XML for example). It will be used to
     *                           check if any overload must be applied to an existing object.
     * @return a list of objects of the wanted class, with all configs applied
     */
    public <T> List<T> collectElementsAsListEntriesWithConfigsApplied(String resourceName, String xPath,
                                                                      Class<T> targetClass, List<T> existingObjectList) {
        Map<String, T> existingObjectMap = new HashMap<>();
        try {
            String childElementName = (String) targetClass.getDeclaredField("ELEMENT_NAME").get(null);
            String confPath = convertToConfigPath(resourceName, xPath.concat("/" + childElementName));
            if (!globalConfig.hasPath(confPath)) {
                return existingObjectList;
            }
            Method nameGetter = targetClass.getMethod("getName");
            Method multipleSourceGetter = targetClass.getMethod("allowMultipleSources");
            boolean allowMultipleSources;
            for (T object : existingObjectList) {
                String objectKey = (String) nameGetter.invoke(object);
                existingObjectMap.put(objectKey, object);
                if (object == existingObjectList.get(0)) {
                    allowMultipleSources = (boolean) multipleSourceGetter.invoke(object);
                    if (!allowMultipleSources) {
                        return collectAnonymousElementList(resourceName, xPath, targetClass);
                    }
                }
            }
            existingObjectMap.putAll(collectElementsAsMapValuesWithConfigsApplied(resourceName, xPath, targetClass, existingObjectMap));
        } catch (NoSuchMethodException | InvocationTargetException | IllegalAccessException | NoSuchFieldException e) {
            throw new RuntimeException(e);
        }
        return new LinkedList<>(existingObjectMap.values());
    }

    /**
     * Collects simple config elements that don't have precise naming keys (such as run-from-pool, or read-data)
     *
     * @param resourceName the name of the resource to look in for the element (eg: 'entityengine').
     * @param xPath        the xPath of the elements
     * @param targetClass  the class of the wanted elements, that will be used in the return List
     * @return a List of objects of {@code targetClass}
     */
    public <T> List<T> collectAnonymousElementList(String resourceName, String xPath, Class<T> targetClass) {
        List<T> objectList = new LinkedList<>();
        try {
            String childElementName = (String) targetClass.getDeclaredField("ELEMENT_NAME").get(null);
            String childElementFieldIdName = null;
            if (Arrays.stream(targetClass.getDeclaredFields())
                    .anyMatch(field -> field.getName().equals("ELEMENT_FIELD_ID_NAME"))) {
                childElementFieldIdName = (String) targetClass.getDeclaredField("ELEMENT_FIELD_ID_NAME").get(null);
            }
            if (childElementFieldIdName == null) {
                childElementFieldIdName = "name";
            }
            String confPath = convertToConfigPath(resourceName, xPath.concat("/" + childElementName));
            if (!globalConfig.hasPath(confPath)) {
                return objectList;
            }
            ConfigValue configValue = globalConfig.getValue(confPath);
            List<? extends ConfigObject> configObjectList = configValue.valueType().equals(ConfigValueType.LIST)
                    ? globalConfig.getObjectList(confPath)
                    : List.of(globalConfig.getObject(confPath));

            for (ConfigObject configObject : configObjectList) {
                String newXPath = getNewXPath(xPath, childElementFieldIdName, childElementName,
                        String.valueOf(configObject.get(childElementFieldIdName).unwrapped()));
                T tObject = UtilGenerics.cast(targetClass.getMethod("loadFromConfig", Map.class, String.class)
                        .invoke(null, configObject.unwrapped(), newXPath));
                objectList.add(tObject);
            }
        } catch (IllegalAccessException | NoSuchFieldException | InvocationTargetException | NoSuchMethodException e) {
            throw new RuntimeException(e);
        }
        return objectList;
    }


    /**
     * Collects all elements of wanted type, regardless of their configuration origin or file.
     * Applies all overloads from typesafe config system.
     *
     * @param resourceName      the name of the resource to look in for the element (eg: 'entityengine').
     * @param xPath             the xPath of the elements
     * @param targetClass       the class of the wanted elements, that will be used in the return List
     * @param existingObjectMap the map (if any) of already existing objects (loaded from XML for example). It will be used to
     *                          check if any overload must be applied to an existing object.
     * @return a Map of objects of the wanted class, with all configs applied. The config object name will be used as map key.
     */
    public <T> Map<String, T> collectElementsAsMapValuesWithConfigsApplied(String resourceName, String xPath,
                                                                           Class<T> targetClass, Map<String, T> existingObjectMap) {
        Map<String, T> objectMap = new LinkedHashMap<>();
        try {
            String childElementName = (String) targetClass.getDeclaredField("ELEMENT_NAME").get(null);
            String childElementFieldIdName = null;
            if (Arrays.stream(targetClass.getDeclaredFields())
                    .anyMatch(field -> field.getName().equals("ELEMENT_FIELD_ID_NAME"))) {
                childElementFieldIdName = (String) targetClass.getDeclaredField("ELEMENT_FIELD_ID_NAME").get(null);
            }
            if (childElementFieldIdName == null) {
                childElementFieldIdName = "name";
            }
            String confPath = convertToConfigPath(resourceName, xPath.concat("/" + childElementName));
            if (!globalConfig.hasPath(confPath)) {
                return objectMap;
            }
            ConfigValue configValue = globalConfig.getValue(confPath);
            List<? extends ConfigObject> configObjectList = configValue.valueType().equals(ConfigValueType.LIST)
                    ? globalConfig.getObjectList(confPath)
                    : List.of(globalConfig.getObject(confPath));
            for (ConfigObject configObject : configObjectList) {

                Map<String, Object> configMap = configObject.unwrapped();
                configMap.keySet().removeAll(existingObjectMap.keySet());
                Set<String> configKeySet = configMap.keySet();
                for (String configKey : configKeySet) {
                    Object currentObj = configMap.get(configKey);
                    Map<String, Object> currentMap;
                    if (currentObj instanceof Map) {
                        currentMap = UtilGenerics.cast(currentObj);
                        if (!currentMap.containsKey(childElementFieldIdName)) {
                            currentMap.put(childElementFieldIdName, configKey);
                        }
                    } else {
                        currentMap = Map.of(childElementFieldIdName, currentObj);
                    }
                    String newXPath = getNewXPath(xPath, childElementFieldIdName, childElementName, configKey);
                    T tObject = UtilGenerics.cast(targetClass.getMethod("loadFromConfig", Map.class, String.class)
                            .invoke(null, currentMap, newXPath));
                    objectMap.put(configKey, tObject);
                }
            }
        } catch (NoSuchMethodException | InvocationTargetException | IllegalAccessException | NoSuchFieldException e) {
            throw new RuntimeException(e);
        }
        return objectMap;
    }

    private static String getNewXPath(String xPath, String configKey, String childElementName, String elementValue) {
        return xPath + "/" + childElementName + "[@" + configKey + "='" + elementValue + "']";
    }

    /**
     * Convert an XML xPath to Hocon syntax by doing the followings :
     * <ul>
     *     <li>Replace all {@code /} by {@code .}</li>
     *     <li>Remove the {@code /} (or {@code .} depending on if the above step is already done) at position 0</li>
     *     <li>Replace all instances of {@code [x]} by {@code .y} (considering {@code y=x-1})</li>
     *     <li>Replace all instances of {@code foo[@name='bar']} by {@code foo.bar} (a sequence other than {@code @name}
     *     is considered as an error)</li>
     *     <li>Remove all {@code @}</li>
     * </ul>
     *
     * @param path the key (properties) or xPath (XML) of the file to override
     * @return a converted path understandable by Lightbend config methods or null if there is an error in the path
     */
    public static String convertToConfigPath(String resourceName, String path) {
        try {
            if (UtilValidate.isEmpty(resourceName)) {
                return convertToConfigPath(path);
            }
            return (resourceName.contains(".")
                    ? resourceName.substring(0, resourceName.lastIndexOf('.'))
                    : resourceName)
                    + "." + convertToConfigPath(path);
        } catch (XPathExpressionException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * See {@link TypesafeConfigImplReader#convertToConfigPath(String, String)}
     */
    public static String convertToConfigPath(String path) throws XPathExpressionException {
        if (path == null || !path.contains("/")) {
            return path;
        }
        if (path.length() >= MAX_PATH_LENGTH) {
            throw new XPathExpressionException("Security error, given to long, max path size allowed is " + MAX_PATH_LENGTH);
        }

        String convertedPath = XML_ATTRIBUTE_PATTERN.matcher(path)
                .replaceAll("[@$1=\"$2\"]")
                .replace("'", "\"");
        convertedPath = NAME_LIKE_ATTRIBUTE_PATTERN.matcher(convertedPath).replaceAll(".");
        if (convertedPath.contains("[@")) {
            return null;
        }

        // find all number list and decrease the number
        List<MatchResult> matchResults = LIST_INDEX_PATTERN.matcher(convertedPath).results().toList();
        if (!matchResults.isEmpty()) {
            int index = 0;
            StringBuilder parsedListPath = new StringBuilder();
            for (MatchResult matchResult : matchResults) {
                int listIndex = Integer.parseInt(matchResult.group(1)) - 1;
                parsedListPath.append(convertedPath, index, matchResult.start())
                        .append(".")
                        .append(listIndex);
                index = matchResult.end();
            }
            convertedPath = parsedListPath.append(convertedPath.substring(index)).toString();
        }

        String jsonPath = STRIP_CHARS_PATTERN.matcher(convertedPath.replace("/", ".")).replaceAll("");
        return jsonPath.substring(1);
    }

    /**
     * Clear config cache
     */
    public void clearCache() {
        CONFIGURATION_CACHE.clear();
    }
}
