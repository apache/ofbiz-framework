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
package org.apache.ofbiz.base.start;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.TimeZone;

/**
 * OFBiz server parameters needed on system startup and retrieved from
 * one of the properties files in the start component
 */
public final class Config {
    /** The default directory where log files are stored. */
    private static final Path DEFAULT_LOG_DIRECTORY = Paths.get("runtime", "logs");

    private final Path ofbizHome;
    private final InetAddress adminAddress;
    private final String adminKey;
    private final int portOffset;
    private final int adminPort;
    private final List<String> loaders;
    private final Path logDir;
    private final boolean shutdownAfterLoad;
    private final boolean useShutdownHook;
    private final boolean configOverloadEnabled;

    /**
     * {@return the directory for log files} Read from {@code ofbiz.log.dir}, resolved against the OFBiz home
     * directory; defaults to {@code runtime/logs}. Startup creates it when it is missing and its parent exists.
     */
    public Path getLogDir() {
        return logDir;
    }

    /**
     * {@return the names of the container loaders to run at startup} Read from the comma-separated
     * {@code ofbiz.start.loaders} property; only containers whose {@code loaders} attribute names one of
     * them are loaded.
     */
    public List<String> getLoaders() {
        return loaders;
    }

    /**
     * {@return whether OFBiz shuts down and exits as soon as all containers are loaded} Read from
     * {@code ofbiz.auto.shutdown}; defaults to {@code false}. Data loading uses it to stop once the data is in.
     */
    public boolean isShutdownAfterLoad() {
        return shutdownAfterLoad;
    }

    /**
     * {@return whether a JVM shutdown hook is registered to stop the containers cleanly} Read from
     * {@code ofbiz.enable.hook}; defaults to {@code true}.
     */
    public boolean isUseShutdownHook() {
        return useShutdownHook;
    }

    /**
     * {@return whether the config overload is enabled} Read from
     * {@code ofbiz.config.overload.enable} or from the {@code -c enable=true} command line; defaults to {@code false}.
     */
    public boolean isConfigOverloadEnable() {
        return configOverloadEnabled;
    }

    /**
     * {@return the address the admin socket binds to and the admin client connects to} Read from
     * {@code ofbiz.admin.host}; defaults to {@code 127.0.0.1}.
     */
    public InetAddress getAdminAddress() {
        return adminAddress;
    }

    /**
     * {@return the shared secret that admin socket commands must start with} Read from {@code ofbiz.admin.key};
     * {@code NA} when the property is missing. A blank key or {@code NA} leaves the admin socket disabled.
     */
    public String getAdminKey() {
        return adminKey;
    }

    /**
     * {@return the admin socket port, with the port offset already added} Read from {@code ofbiz.admin.port};
     * {@code 0} (plus the offset) when missing or not a number. A port of {@code 0} disables the admin socket.
     */
    public int getAdminPort() {
        return adminPort;
    }

    /**
     * {@return the number added to every port OFBiz listens on} Taken from the {@code --portoffset} startup
     * option; {@code 0} when the option is not given.
     */
    public int getPortOffset() {
        return portOffset;
    }

    /**
     * {@return the absolute, normalized OFBiz home directory} Read from {@code ofbiz.home}; defaults to the
     * current working directory. Startup also copies it to the {@code ofbiz.home} system property.
     */
    public Path getOfbizHome() {
        return ofbizHome;
    }

    Config(List<StartupCommand> ofbizCommands) throws StartupException {

        // fetch OFBiz Properties object
        Properties props = getPropertiesFile(ofbizCommands);

        // set this class fields
        ofbizHome = getOfbizHome(getProperty(props, "ofbiz.home", "."));
        adminAddress = getAdminAddress(getProperty(props, "ofbiz.admin.host", "127.0.0.1"));
        adminKey = getProperty(props, "ofbiz.admin.key", "NA");
        portOffset = getPortOffsetValue(ofbizCommands, "0");
        adminPort = getAdminPort(props, 0, portOffset);
        loaders = Arrays.asList(getProperty(props, "ofbiz.start.loaders", "").split(","));
        logDir = getAbsolutePath(props, "ofbiz.log.dir", DEFAULT_LOG_DIRECTORY, ofbizHome);
        shutdownAfterLoad = "true".equalsIgnoreCase(getProperty(props, "ofbiz.auto.shutdown", "false"));
        useShutdownHook = "true".equalsIgnoreCase(getProperty(props, "ofbiz.enable.hook", "true"));
        configOverloadEnabled = isConfigOverloadEnabled(ofbizCommands, props);

        System.out.println("Set OFBIZ_HOME to - " + ofbizHome);

        // set system properties
        System.setProperty("ofbiz.home", ofbizHome.toString());
        System.setProperty("java.awt.headless", getProperty(props, "java.awt.headless", "true"));
        // set default locale and timezone
        Locale.setDefault(getDefaultLocale(props, "en"));
        TimeZone.setDefault(getDefaultTimeZone(props));
    }

    /**
     *
     * -c enable=true or any other config command is present on the command line enables the config overload
     * even when the ofbiz.config.overload.enable property is not set; DefaultConfiguration relies on this flag
     * to decide whether the HOCON override reader must be created
     * @param ofbizCommands
     * @param props
     * @return true if ofbiz.config.overload.enable true or enable=true is true or (enable != false and any config cmd is present)
     */
    private static boolean isConfigOverloadEnabled(List<StartupCommand> ofbizCommands, Properties props) {
        Map<String, String> configCmds = StartupCommandUtil.getConfigCommandProps(ofbizCommands);
        return "true".equalsIgnoreCase(getProperty(props, "ofbiz.config.overload.enable", "false"))
                || "true".equalsIgnoreCase(configCmds.get("enable"))
                || (!"false".equalsIgnoreCase(configCmds.get("enable"))
                && !configCmds.isEmpty());
    }

    private static String getProperty(Properties props, String key, String defaultValue) {
        return Optional.ofNullable(System.getProperty(key))
                .orElse(props.getProperty(key, defaultValue));
    }

    private static Path getOfbizHome(String homeProp) {
        return Paths.get(homeProp).toAbsolutePath().normalize();
    }

    private static Path getAbsolutePath(Properties props, String key, Path defaultValue, Path ofbizHome) {
        return Paths.get(getProperty(props, key,
                ofbizHome.resolve(props.getProperty(key, defaultValue.toString())).toString()));
    }

    private Properties getPropertiesFile(List<StartupCommand> ofbizCommands) throws StartupException {
        String fileName = determineOfbizPropertiesFileName(ofbizCommands);
        String fullyQualifiedFileName = "org/apache/ofbiz/base/start/" + fileName;
        Properties props = new Properties();

        try (InputStream propsStream = getClass().getClassLoader().getResourceAsStream(fullyQualifiedFileName)) {
            props.load(propsStream);
        } catch (IOException e) {
            throw new StartupException(e);
        }

        System.out.println("Config.java using configuration file " + fileName);
        return props;
    }

    private static String determineOfbizPropertiesFileName(List<StartupCommand> ofbizCommands) {
        if (ofbizCommands.stream().anyMatch(
                option -> option.getName().equals(StartupCommandUtil.StartupOption.LOAD_DATA.getName()))) {
            return "load-data.properties";
        } else if (ofbizCommands.stream().anyMatch(
                option -> option.getName().equals(StartupCommandUtil.StartupOption.TEST.getName()))) {
            return "test.properties";
        }
        return "start.properties";
    }

    private static int getPortOffsetValue(List<StartupCommand> ofbizCommands, String defaultOffset) throws StartupException {
        String extractedPortOffset = ofbizCommands.stream()
                .filter(command -> command.getName().equals(StartupCommandUtil.StartupOption.PORTOFFSET.getName()))
                .findFirst()
                .map(ofbizCommand -> ofbizCommand.getProperties().keySet().iterator().next())
                .orElse(defaultOffset);
        try {
            return Integer.parseInt(extractedPortOffset);
        } catch (NumberFormatException e) {
            throw new StartupException("invalid portoffset number: " + extractedPortOffset, e);
        }
    }

    private static int getAdminPort(Properties props, int defaultAdminPort, int portOffsetValue) {
        String adminPortStr = getProperty(props, "ofbiz.admin.port", String.valueOf(defaultAdminPort));
        try {
            return Integer.parseInt(adminPortStr) + portOffsetValue;
        } catch (NumberFormatException e) {
            System.out.println("Error parsing admin port: " + adminPortStr + " -- " + e.getMessage());
            return defaultAdminPort + portOffsetValue;
        }
    }

    private static InetAddress getAdminAddress(String serverHost) throws StartupException {
        try {
            return InetAddress.getByName(serverHost);
        } catch (UnknownHostException e) {
            throw new StartupException(e);
        }
    }

    private static Locale getDefaultLocale(Properties props, String defaultLocale) {
        String localeString = getProperty(props, "ofbiz.locale.default", defaultLocale);
        String locales[] = localeString.split("_");
        Locale locale = null;
        switch (locales.length) {
        case 1:
            locale = Locale.of(locales[0]);
            break;
        case 2:
            locale = Locale.of(locales[0], locales[1]);
            break;
        case 3:
            locale = Locale.of(locales[0], locales[1], locales[2]);
            break;
        default:
            throw new IllegalArgumentException("The combination of properties, ofbiz.locale.default and defaultLocale is invalid. "
                    + Arrays.toString(locales));
        }
        System.setProperty("user.language", localeString);
        return locale;
    }

    private static TimeZone getDefaultTimeZone(Properties props) {
        String defaultTimezone = getProperty(props, "ofbiz.timeZone.default", TimeZone.getDefault().getID());
        return TimeZone.getTimeZone(defaultTimezone);
    }
}
