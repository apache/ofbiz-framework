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
import java.util.List;

/**
 * A {@link ConfigurationInterface} factory.
 */
public class ConfigurationFactory {

    private static volatile ConfigurationInterface configInstance = null;

    /**
     * Gets {@code configInstance}. Create an empty one if needed.
     *
     * @return the instance of {@code configInstance}
     */
    public static ConfigurationInterface getInstance() {
        return getInstance(List.of());
    }

    /**
     * Gets {@code configInstance}. Create a new one if needed by loading file at {@code configPath}
     *
     * @param configPath the override configuration file
     * @return the instance of {@code configInstance}
     */
    public static ConfigurationInterface getInstance(File configPath) {
        ConfigurationInterface localConfig = configInstance;
        if (localConfig == null) {
            synchronized (ConfigurationFactory.class) {
                localConfig = configInstance;
                if (localConfig == null) {
                    localConfig = configPath == null
                            ? new DefaultConfiguration()
                            : new DefaultConfiguration(configPath);
                    configInstance = localConfig;
                }
            }
        }
        return localConfig;
    }

    /**
     * Gets {@code configInstance}. Create a new one if needed by loading all files in {@code configPaths}
     *
     * @param configPaths list of override configuration files
     * @return the instance of {@code configInstance}
     */
    public static ConfigurationInterface getInstance(List<File> configPaths) {
        return getInstance(configPaths, null);
    }

    /**
     * Gets {@code configInstance}. Create a new one if needed by loading all files in {@code configPaths} and only
     * the environment variables starting with {@code configEnvPrefix} (all of them when {@code configEnvPrefix} is empty).
     *
     * @param configPaths list of override configuration files
     * @param configEnvPrefix   prefix of the environment variables to load into the config context, may be {@code null}
     * @return the instance of {@code configInstance}
     */
    public static ConfigurationInterface getInstance(List<File> configPaths, String configEnvPrefix) {
        return getInstance(configPaths, configEnvPrefix, false);
    }

    /**
     * Gets {@code configInstance}. Create a new one if needed by loading all files in {@code configPaths} and only
     * the environment variables starting with {@code configEnvPrefix} (all of them when {@code configEnvPrefix} is empty).
     *
     * @param configPaths list of override configuration files
     * @param configEnvPrefix   prefix of the environment variables to load into the config context, may be {@code null}
     * @param stripPrefix when {@code true} and {@code configEnvPrefix} is set, the prefix is stripped from the key of
     *                    each loaded environment variable
     * @return the instance of {@code configInstance}
     */
    public static ConfigurationInterface getInstance(List<File> configPaths, String configEnvPrefix, boolean stripPrefix) {
        ConfigurationInterface localConfig = configInstance;
        if (localConfig == null) {
            synchronized (ConfigurationFactory.class) {
                localConfig = configInstance;
                if (localConfig == null) {
                    localConfig = new DefaultConfiguration(configPaths, configEnvPrefix, stripPrefix);
                    configInstance = localConfig;
                }
            }
        }
        return localConfig;
    }

    /**
     * @return resets and returns a new empty {@code configInstance}
     */
    public static ConfigurationInterface resetAndGet() {
        return resetAndGet(List.of());
    }

    /**
     * @return resets and returns a new empty {@code configInstance}
     */
    public static ConfigurationInterface resetAndGet(List<File> configPaths) {
        return resetAndGet(configPaths, null);
    }

    /**
     * Resets and returns a new {@code configInstance} loading all files in {@code configPaths} and only the
     * environment variables starting with {@code configEnvPrefix} (all of them when {@code configEnvPrefix} is empty).
     *
     * @param configPaths list of override configuration files
     * @param configEnvPrefix   prefix of the environment variables to load into the config context, may be {@code null}
     * @return the new instance of {@code configInstance}
     */
    public static ConfigurationInterface resetAndGet(List<File> configPaths, String configEnvPrefix) {
        return resetAndGet(configPaths, configEnvPrefix, false);
    }

    /**
     * Resets and returns a new {@code configInstance} loading all files in {@code configPaths} and only the
     * environment variables starting with {@code configEnvPrefix} (all of them when {@code configEnvPrefix} is empty).
     *
     * @param configPaths list of override configuration files
     * @param configEnvPrefix   prefix of the environment variables to load into the config context, may be {@code null}
     * @param stripPrefix when {@code true} and {@code configEnvPrefix} is set, the prefix is stripped from the key of
     *                    each loaded environment variable
     * @return the new instance of {@code configInstance}
     */
    public static ConfigurationInterface resetAndGet(List<File> configPaths, String configEnvPrefix, boolean stripPrefix) {
        configInstance = null;
        return getInstance(configPaths, configEnvPrefix, stripPrefix);
    }

}
