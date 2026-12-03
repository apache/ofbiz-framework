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
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.stream.Collectors;
import java.util.regex.Pattern;

import org.apache.ofbiz.base.conversion.ConversionException;
import org.apache.ofbiz.base.conversion.Converters;
import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.UtilGenerics;
import org.apache.ofbiz.base.util.UtilMisc;
import org.apache.ofbiz.base.util.UtilValidate;

import javax.xml.xpath.XPathExpressionException;

public class TypesafeConfigImplReader implements ConfigurationReaderInterface {
    private static final String MODULE = TypesafeConfigImplReader.class.getName();
    private Config globalConfig = ConfigFactory.empty();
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
        globalConfig = UtilValidate.isNotEmpty(confOverload)
                ? ConfigFactory.load(confOverload)
                : ConfigFactory.load();
    }

    public TypesafeConfigImplReader(File confOverload) {
        this(List.of(confOverload), null);
    }

    public TypesafeConfigImplReader(List<File> confOverloads) {
        this(confOverloads, null);
    }

    public TypesafeConfigImplReader(List<File> confOverloads, String configEnvPrefix) {
        this(confOverloads, configEnvPrefix, false);
    }

    public TypesafeConfigImplReader(List<File> confOverloads, String configEnvPrefix, boolean stripPrefix) {
        this.globalConfig = initGlobalConfig(confOverloads, configEnvPrefix, stripPrefix);
    }

    /**
     * Specific initializer for Typesafe reader implementation, since its must be able to load multiple files.
     *
     * @param confFiles   the list of files that will be loaded.
     * @param configEnvPrefix   when not empty, only environment variables starting with this prefix are loaded into the
     *                    config context; otherwise all environment variables are loaded.
     * @param stripPrefix when {@code true} and {@code configEnvPrefix} is set, the prefix is stripped from the key of
     *                    each loaded variable.
     */
    private static Config initGlobalConfig(List<File> confFiles, String configEnvPrefix, boolean stripPrefix) {
        Debug.logInfo("Collect available configuration", MODULE);
        List<Config> configsToLoad = UtilMisc.toList(
                environmentConfig(configEnvPrefix, stripPrefix),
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

    /**
     * Returns the environment variables as a typesafe {@link Config}. When {@code configEnvPrefix} is not empty, only the
     * variables whose name starts with the prefix are kept.
     *
     * @param configEnvPrefix   the environment variable prefix to filter on, or {@code null}/empty to load all variables
     * @param stripPrefix when {@code true} and {@code configEnvPrefix} is set, the prefix is stripped from the kept keys,
     *                    so that e.g. with prefix {@code OFB_} the variable {@code OFB_entityengine.someKey} is
     *                    loaded as {@code entityengine.someKey}
     * @return a {@link Config} holding the (possibly filtered) environment variables
     */
    private static Config environmentConfig(String configEnvPrefix, boolean stripPrefix) {
        if (UtilValidate.isEmpty(configEnvPrefix)) {
            return ConfigFactory.systemEnvironment();
        }
        return environmentConfig(configEnvPrefix, stripPrefix, System.getenv());
    }

    /**
     * Visible for testing: builds a {@link Config} from the given environment map, keeping only the entries whose
     * key starts with {@code configEnvPrefix} and optionally stripping the prefix from the kept keys.
     *
     * @param configEnvPrefix   the environment variable prefix to filter on
     * @param stripPrefix when {@code true}, the prefix is stripped from the kept keys
     * @param environment the environment variables to filter
     * @return a {@link Config} holding the filtered environment variables
     */
    static Config environmentConfig(String configEnvPrefix, boolean stripPrefix, Map<String, String> environment) {
        Map<String, String> filtered = environment.entrySet().stream()
                .filter(entry -> entry.getKey() != null && entry.getKey().startsWith(configEnvPrefix))
                .map(entry -> Map.entry(stripPrefix
                        ? entry.getKey().substring(configEnvPrefix.length())
                        : entry.getKey(), entry.getValue()))
                .filter(entry -> !stripPrefix || !entry.getKey().isEmpty())
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (first, second) -> first, TreeMap::new));
        Debug.logInfo("Loaded " + filtered.size() + " environment variable(s) with prefix '" + configEnvPrefix + "'", MODULE);
        return ConfigFactory.parseMap(filtered);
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
        String configPath = convertToConfigPath(resourceName, key);
        if (configPath == null) {
            return "";
        }
        String value = resolveConfigPath(configPath);
        if (value == null && !key.startsWith("/")) { // property case, escaping xml xpaths
            value = resolveConfigPath(convertToConfigPath(resourceName, '"' + key + '"'));
        }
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
        try {
            return configObject.get(convertToConfigPath(key));
        } catch (XPathExpressionException e) {
            Debug.logError("Error getting value from typesafe configs", MODULE);
            return null;
        }
    }

    /**
     * Returns the raw HOCON config objects found at {@code resourceName/xPath/childElementName} as unwrapped maps.
     * This is a pure lookup: it does not instantiate typed objects, that is the caller's responsibility.
     *
     * @param resourceName     the name of the resource (eg: 'entityengine')
     * @param xPath            the xPath of the parent elements
     * @param childElementName the name of the child element (typically the {@code ELEMENT_NAME} constant)
     * @return a list of unwrapped config maps, empty if the path does not exist
     */
    public List<Map<String, Object>> getConfigElementMaps(String resourceName, String xPath, String childElementName) {
        String confPath = convertToConfigPath(resourceName, xPath.concat("/" + childElementName));
        if (!globalConfig.hasPath(confPath)) {
            return List.of();
        }
        ConfigValue configValue = globalConfig.getValue(confPath);
        List<? extends ConfigObject> configObjectList = configValue.valueType().equals(ConfigValueType.LIST)
                ? globalConfig.getObjectList(confPath)
                : List.of(globalConfig.getObject(confPath));
        return configObjectList.stream()
                .map(ConfigObject::unwrapped)
                .collect(Collectors.toList());
    }

    /**
     * Checks whether a HOCON config path exists for the given resource and xPath/childElementName.
     *
     * @param resourceName     the name of the resource (eg: 'entityengine')
     * @param xPath            the xPath of the parent elements
     * @param childElementName the name of the child element
     * @return true if the path exists in the loaded HOCON config
     */
    public boolean hasConfigPath(String resourceName, String xPath, String childElementName) {
        String confPath = convertToConfigPath(resourceName, xPath.concat("/" + childElementName));
        return globalConfig.hasPath(confPath);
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

        // Normalize attribute quotes, then convert name-like predicates to path segments
        String convertedPath = XML_ATTRIBUTE_PATTERN.matcher(path).replaceAll("[@$1=\"$2\"]");
        convertedPath = convertedPath.replace('\'', '"');
        convertedPath = NAME_LIKE_ATTRIBUTE_PATTERN.matcher(convertedPath).replaceAll(".");
        if (convertedPath.contains("[@")) {
            return null;
        }

        // Decrement list indices [n] -> .n-1 in a single pass (no intermediate MatchResult list)
        Matcher listMatcher = LIST_INDEX_PATTERN.matcher(convertedPath);
        if (listMatcher.find()) {
            StringBuilder sb = new StringBuilder(convertedPath.length());
            do {
                int listIndex = Integer.parseInt(listMatcher.group(1)) - 1;
                listMatcher.appendReplacement(sb, "." + listIndex);
            } while (listMatcher.find());
            listMatcher.appendTail(sb);
            convertedPath = sb.toString();
        }

        // Replace / with . and strip @, |, ,, ]
        String jsonPath = STRIP_CHARS_PATTERN.matcher(convertedPath.replace("/", ".")).replaceAll("");
        return jsonPath.substring(1);
    }
}
