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
 *******************************************************************************/
package org.apache.ofbiz.base.start;

import java.io.PrintStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.CommandLineParser;
import org.apache.commons.cli.DefaultParser;
import org.apache.commons.cli.help.HelpFormatter;
import org.apache.commons.cli.help.TextHelpAppendable;
import org.apache.commons.cli.Option;
import org.apache.commons.cli.OptionGroup;
import org.apache.commons.cli.Options;
import org.apache.commons.cli.ParseException;

/**
 * A utility class for processing OFBiz command line arguments
 *
 * <p>
 * Defines OFBiz startup options called through main e.g. --load-data or --help
 * in addition to utility methods for parsing and handling these options
 *
 */
public final class StartupCommandUtil {

    private StartupCommandUtil() { }
    /*
     * Make sure of defining the same set of values in:
     * - The StartupOptions in the StartupOption enum
     * - The commons-cli options (e.g. HELP, START, etc ...)
     * - The getOfbizStartupOptions method
     * Keeping these items in sync means that OFBiz behaves correctly
     * while being decoupled from the commons-cli library and the only
     * place where commons-cli is used is in this class
     */

    /**
     * The command-line options OFBiz accepts, each identified by its long name.
     */
    public enum StartupOption {
        /** {@code --help} ({@code -?}): prints the usage and exits. */
        HELP("help"),
        /** {@code --load-data} ({@code -l}): creates the tables and loads data, with {@code key=value} arguments. */
        LOAD_DATA("load-data"),
        /** {@code --portoffset} ({@code -o}): adds a non-negative number to every port OFBiz listens on. */
        PORTOFFSET("portoffset"),
        /** {@code --shutdown} ({@code -d}): asks a running server to stop through the admin socket. */
        SHUTDOWN("shutdown"),
        /** {@code --start} ({@code -u}): starts the server; also the command used when none is given. */
        START("start"),
        /** {@code --status} ({@code -s}): asks a running server for its state through the admin socket. */
        STATUS("status"),
        /** {@code --configuration} ({@code -c}): send configuration overload, with {@code key=value} arguments */
        CONFIG("configuration"),
        /** {@code --test} ({@code -t}): runs the integration tests, with {@code key=value} arguments to select them. */
        TEST("test");

        private String name;
        StartupOption(String name) {
            this.name = name;
        }
        /**
         * {@return the long option name, without the leading dashes} It is also the name of the matching
         * {@link StartupCommand}.
         */
        public String getName() {
            return name;
        }
    }

    private static final Option HELP = Option.builder("?")
            .longOpt(StartupOption.HELP.getName())
            .desc("Prints this help screen to the user")
            .hasArg(false)
            .get();
    private static final Option LOAD_DATA = Option.builder("l")
            .longOpt(StartupOption.LOAD_DATA.getName())
            .desc("Creates tables/load data e.g:"
                    + System.lineSeparator()
                    + "-l readers=seed,demo,ext"
                    + System.lineSeparator()
                    + "-l file=/tmp/dataload1.xml,/tmp/dataload2.xml"
                    + System.lineSeparator()
                    + "-l dir=directory/of/files"
                    + System.lineSeparator()
                    + "-l component=base"
                    + System.lineSeparator()
                    + "-l delegator=default"
                    + System.lineSeparator()
                    + "-l group=org.apache.ofbiz"
                    + System.lineSeparator()
                    + "-l timeout=7200"
                    + System.lineSeparator()
                    + "-l create-pks"
                    + System.lineSeparator()
                    + "-l drop-pks"
                    + System.lineSeparator()
                    + "-l create-constraints"
                    + System.lineSeparator()
                    + "-l drop-constraints"
                    + System.lineSeparator()
                    + "-l create-fks"
                    + System.lineSeparator()
                    + "-l maintain-txs"
                    + System.lineSeparator()
                    + "-l try-inserts"
                    + System.lineSeparator()
                    + "-l repair-columns"
                    + System.lineSeparator()
                    + "-l continue-on-failure")
            .numberOfArgs(2)
            .valueSeparator('=')
            .optionalArg(true)
            .argName("key=value")
            .get();
    private static final Option PORTOFFSET = Option.builder("o")
            .longOpt(StartupOption.PORTOFFSET.getName())
            .desc("Offsets all default ports for OFBiz")
            .hasArg()
            .argName("offset")
            .optionalArg(false)
            .get();
    private static final Option SHUTDOWN = Option.builder("d")
            .longOpt(StartupOption.SHUTDOWN.getName())
            .desc("Shutdown OFBiz")
            .hasArg(false)
            .get();
    private static final Option START = Option.builder("u")
            .longOpt(StartupOption.START.getName())
            .desc("Start OFBiz")
            .hasArg(false)
            .get();
    private static final Option STATUS = Option.builder("s")
            .longOpt(StartupOption.STATUS.getName())
            .desc("Gives the status of OFBiz")
            .hasArg(false)
            .get();
    private static final Option TEST = Option.builder("t")
            .longOpt(StartupOption.TEST.getName())
            .desc("Runs the selected test or all if none selected e.g.: "
                    + "--test component=entity"
                    + System.lineSeparator()
                    + "--test suitename=entitytests"
                    + System.lineSeparator()
                    + "--test case=entity-query-tests"
                    + System.lineSeparator()
                    + "--test loglevel=warning"
                    + System.lineSeparator()
                    + "--test case=entity-query-tests --test method=testSpecificMethod (requires case=; only "
                    + "applies when case= resolves to a jupiter-test-suite - scopes the run to that one "
                    + "@Test method instead of the whole class. Caution: a method run alone may behave "
                    + "differently than as part of the full class if it implicitly depends on a sibling "
                    + "method - see JupiterClassRunner's javadoc)")
            .numberOfArgs(2)
            .valueSeparator('=')
            .optionalArg(true)
            .argName("key=value")
            .get();
    private static final Option CONFIG = Option.builder("c")
            .longOpt(StartupOption.CONFIG.getName())
            .desc("Runs ofbiz with dedicated configuration files to override default ofbiz configuration: "
                    + System.lineSeparator()
                    + "-c file=myConf1.conf,myConf2.conf"
                    + System.lineSeparator()
                    + "-c enable=true (true by default if any config command is present, except if enable is forced to false)"
                    + System.lineSeparator()
                    + "-c env-prefix=OFB_ (only environment variables starting with the given prefix are loaded into the typesafe config context)"
                    + System.lineSeparator()
                    + "-c strip-prefix=true (with env-prefix, strip the prefix from the key of each loaded environment variable)")
            .numberOfArgs(2)
            .valueSeparator('=')
            .optionalArg(true)
            .argName("key=value")
            .get();

    static List<StartupCommand> parseOfbizCommands(final String[] args) throws StartupException {
        CommandLine commandLine = null;
        CommandLineParser parser = new DefaultParser();
        try {
            commandLine = parser.parse(StartupCommandUtil.getOfbizStartupOptions(), args);
        } catch (ParseException e) {
            throw new StartupException(e.getMessage());
        }
        validateAllCommandArguments(commandLine);
        return mapCommonsCliOptionsToStartupCommands(commandLine);
    }

    static void printOfbizStartupHelp(final PrintStream printStream) {
        HelpFormatter.Builder builder = HelpFormatter.builder();
        builder.setShowSince(false);
        builder.setHelpAppendable(new TextHelpAppendable(printStream));
        HelpFormatter formatter = builder.get();
        try {
            formatter.printHelp(
                    "ofbiz|ofbizDebug|ofbizBackground",
                    System.lineSeparator() + "Executes OFBiz command e.g. start, shutdown, check status, etc",
                    getOfbizStartupOptions(),
                    "note: Only one command can execute at a time. Portoffset and config may be appended."
                        + System.lineSeparator()
                        + "Also a command must be invoked separately for each argument e.g."
                        + System.lineSeparator()
                        + "gradlew \"ofbiz --test component=somecomp --test case=somecase\"",
                    true);
        } catch (Exception e) {
            // In case of any exception during help printing, print a simple help message without formatting
            printStream.println("Usage: ofbiz|ofbizDebug|ofbizBackground [options]");
        }
    }

    static void highlightAndPrintErrorMessage(String errorMessage) {
        System.err.println(
                "==============================================================================="
                + System.lineSeparator()
                + errorMessage
                + System.lineSeparator()
                + "===============================================================================");
    }

    private static Options getOfbizStartupOptions() {
        OptionGroup ofbizCommandOptions = new OptionGroup();
        ofbizCommandOptions.addOption(HELP);
        ofbizCommandOptions.addOption(LOAD_DATA);
        ofbizCommandOptions.addOption(SHUTDOWN);
        ofbizCommandOptions.addOption(START);
        ofbizCommandOptions.addOption(STATUS);
        ofbizCommandOptions.addOption(TEST);

        Options options = new Options();
        options.addOptionGroup(ofbizCommandOptions);
        options.addOption(PORTOFFSET);
        options.addOption(CONFIG);
        return options;
    }

    private static List<StartupCommand> mapCommonsCliOptionsToStartupCommands(final CommandLine commandLine) {
        Set<Option> uniqueOptions = new HashSet<>(Arrays.asList(commandLine.getOptions()));
        return uniqueOptions.stream()
                .map(option -> new StartupCommand.Builder(option.getLongOpt())
                    .properties(populateMapFromProperties(commandLine.getOptionProperties(option.getLongOpt())))
                    .build())
                .collect(Collectors.toList());
    }

    private static Map<String, String> populateMapFromProperties(final Properties properties) {
        return properties.entrySet().stream().collect(Collectors.toMap(
                entry -> String.valueOf(entry.getKey()),
                entry -> String.valueOf(entry.getValue())));
    }

    private static void validateAllCommandArguments(CommandLine commandLine) throws StartupException {
        // Make sure no extra options are passed
        if (!commandLine.getArgList().isEmpty()) {
            throw new StartupException("unrecognized options / properties: " + commandLine.getArgList());
        }
        // PORTOFFSET validation
        if (commandLine.hasOption(StartupOption.PORTOFFSET.getName())) {
            Properties optionProperties = commandLine.getOptionProperties(StartupOption.PORTOFFSET.getName());
            try {
                int portOffset = Integer.parseInt(optionProperties.keySet().iterator().next().toString());
                if (portOffset < 0) {
                    throw new StartupException("you can only pass positive integers to the option --" + StartupOption.PORTOFFSET.getName());
                }
            } catch (NumberFormatException e) {
                throw new StartupException("you can only pass positive integers to the option --" + StartupOption.PORTOFFSET.getName(), e);
            }
        }
    }

    private static Map<String, String> getCommandProps(List<StartupCommand> ofbizCommands, String name) {
        return ofbizCommands.stream()
                .filter(command -> command.getName().equals(name))
                .map(StartupCommand::getProperties)
                .findFirst().orElse(Map.of());
    }

    public static Map<String, String> getConfigCommandProps(List<StartupCommand> ofbizCommands) {
        return getCommandProps(ofbizCommands, StartupCommandUtil.StartupOption.CONFIG.getName());
    }
}
