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

import java.util.HashMap;
import java.util.Map;

/**
 * A command line argument passed to OFBiz
 *
 * <p>
 * A {@code StartupCommand} represents a processed command line argument passed
 * to OFBiz such that it is no longer a raw string but an instance of this class.
 * For example: {@code java -jar build/libs/ofbiz.jar --status} where status is a command.
 *
 */
public final class StartupCommand {
    private String name;
    private Map<String, String> properties;

    /**
     * {@return the long name of the command-line option, such as {@code load-data} or {@code portoffset}} Compare
     * it with {@link StartupCommandUtil.StartupOption#getName()}.
     */
    public String getName() {
        return name;
    }
    /**
     * {@return the {@code key=value} arguments given to the option, such as {@code readers -> seed,demo} for
     * {@code -l readers=seed,demo}} A bare argument is a key mapped to {@code "true"}, so {@code --portoffset 10}
     * gives {@code 10 -> true}. The map is empty when the option has no argument, and {@code null} for a command
     * built without {@link Builder#properties(Map)} or {@link Builder#addProperty(String, String)}.
     */
    public Map<String, String> getProperties() {
        return properties;
    }

    private StartupCommand(Builder builder) {
        this.name = builder.name;
        this.properties = builder.properties;
    }

    /**
     * Builder for a {@link StartupCommand}: the option name is required, the arguments are optional.
     */
    public static class Builder {
        //required parameters
        private final String name;

        //optional parameters
        private Map<String, String> properties;

        /**
         * Starts a command for the given option.
         * @param name the long name of the command-line option, as returned by {@link StartupCommand#getName()}
         */
        public Builder(String name) {
            this.name = name;
        }

        /**
         * Properties builder.
         * @param properties the properties
         * @return the builder
         */
        public Builder properties(Map<String, String> properties) {
            this.properties = properties;
            return this;
        }

        /**
         * Add property builder.
         * @param key   the key
         * @param value the value
         * @return the builder
         */
        public Builder addProperty(String key, String value) {
            if (properties == null) {
                properties = new HashMap<>();
            }
            properties.put(key, value);
            return this;
        }

        /**
         * Build startup command.
         * @return the startup command
         */
        public StartupCommand build() {
            return new StartupCommand(this);
        }
    }
}
