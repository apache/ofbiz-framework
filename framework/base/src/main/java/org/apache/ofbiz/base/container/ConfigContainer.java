/*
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
 */
package org.apache.ofbiz.base.container;

import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.apache.ofbiz.base.config.ConfigurationFactory;
import org.apache.ofbiz.base.start.Config;
import org.apache.ofbiz.base.start.Start;
import org.apache.ofbiz.base.start.StartupCommand;
import org.apache.ofbiz.base.start.StartupCommandUtil;
import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.FileUtil;
import org.apache.ofbiz.base.util.StringUtil;

import org.apache.ofbiz.base.util.UtilURL;
import org.apache.ofbiz.base.util.UtilValidate;

/**
 * This component inits the unified configuration system.
 * The config overload is actually loaded by {@link #loadConfigOverload}, called at the very beginning of the
 * startup sequence, before all other components, in order to load all needed configs (like entityengine or
 * serviceengine) with the HOCON overload already in place. Once it is loaded, other containers can access the
 * configs that have been built; this container's {@link #init} only re-applies the same overload.
 */
public class ConfigContainer implements Container {

    private static final String MODULE = ConfigContainer.class.getName();

    private String name;

    @Override
    public void init(List<StartupCommand> ofbizCommands, String name, String configFile) throws ContainerException {
        this.name = name;
        loadConfigOverload(ofbizCommands);
    }

    /**
     * Loads the HOCON config overload into the unified configuration system and reloads the debug levels from it.
     * This must run before any other container (it is called at the very beginning of the startup sequence), so
     * that no component - cache, logging, entity or service engines - reads configuration values before the
     * overload is in place. Calling it again, as {@link #init} does, is harmless: the configuration is simply
     * rebuilt with the same files.
     *
     * @param ofbizCommands the parsed command line arguments used to locate the overload files and options
     * @throws ContainerException when a config file given on the command line cannot be located
     */
    public static void loadConfigOverload(List<StartupCommand> ofbizCommands) throws ContainerException {
        Map<String, String> configProps = StartupCommandUtil.getConfigCommandProps(ofbizCommands);
        Config cfg = Start.getInstance().getConfig();
        boolean overloadEnabled = cfg != null && cfg.isConfigOverloadEnable();
        String configEnvPrefix = configProps.getOrDefault("env-prefix", "");
        boolean stripConfigPrefix = Boolean.parseBoolean(
                configProps.getOrDefault("strip-prefix", "false"));
        if ((configProps.isEmpty() && !overloadEnabled)
                || "false".equals(configProps.get("enable"))) {
            Debug.logWarning("[Config override] disabled ", MODULE);
            return;
        }
        Debug.logWarning("[Config override] enabled ", MODULE);
        if (UtilValidate.isNotEmpty(configEnvPrefix)) {
            Debug.logWarning("[Config override] loading only environment variables with prefix '" + configEnvPrefix + "'"
                    + (stripConfigPrefix ? " (prefix stripped from keys)" : ""), MODULE);
        }

        List<File> hoconFiles = new ArrayList<>(parseFileListToLoadFromStartArguments(configProps.get("file")));
        try {
            List<File> configFilesInConfDir = FileUtil.findFiles("conf", null, "config", null);
            if (!configFilesInConfDir.isEmpty()) {
                hoconFiles.addAll(configFilesInConfDir);
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        if (UtilValidate.isEmpty(hoconFiles)) {
            Debug.logWarning("[Config override] config file loaded", MODULE);
            return;
        }
        if (Debug.warningOn()) {
            hoconFiles.forEach(file -> Debug.logWarning("[Config override] Loading file: " + file, MODULE));
        }
        ConfigurationFactory.resetAndGet(hoconFiles, configEnvPrefix, stripConfigPrefix);
        Debug.reloadFromConfig();
    }

    @Override
    public boolean start() throws ContainerException {
        return true;
    }

    @Override
    public void stop() throws ContainerException {
    }

    @Override
    public String getName() {
        return name;
    }

    private static List<File> parseFileListToLoadFromStartArguments(String fileProp) throws ContainerException {
        List<String> fileNames = new ArrayList<>();
        Optional.ofNullable(fileProp).ifPresent(props -> fileNames.addAll(StringUtil.split(props, ",")));

        List<URL> fileUrls = new ArrayList<>();
        for (String file : fileNames) {
            URL url = UtilURL.fromResource(file);
            if (url == null) {
                throw new ContainerException("Unable to locate config file: " + file);
            } else {
                fileUrls.add(url);
            }
        }
        return fileUrls.stream().map(url -> {
            try {
                return new File(url.toURI());
            } catch (URISyntaxException e) {
                throw new RuntimeException(e);
            }
        }).toList();
    }

}
