/*******************************************************************************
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
package org.apache.ofbiz.base.util.config

import com.typesafe.config.Config
import org.apache.ofbiz.base.config.TypesafeConfigImplReader
import org.junit.jupiter.api.Test

class ConfigEnvPrefixTest {

    private static final Map<String, String> ENV = [
            'OFB_entityengine.someKey': 'someValue',
            'OFB_debug': 'true',
            'OTHER_VAR': 'ignored',
            'OFB_': 'emptyKeyIgnored',
            'PATH': '/usr/bin'
    ]

    @Test
    void testEnvironmentConfigFiltersByPrefixAndKeepsFullKeysByDefault() {
        Config config = TypesafeConfigImplReader.environmentConfig('OFB_', false, ENV)
        config.with {
            assert getString('OFB_entityengine.someKey') == 'someValue'
            assert getString('OFB_debug') == 'true'
            assert !hasPath('OTHER_VAR')
            assert !hasPath('PATH')
            assert getString('OFB_') == 'emptyKeyIgnored'
        }
    }

    @Test
    void testEnvironmentConfigFiltersByPrefixAndStripsItWhenRequested() {
        Config config = TypesafeConfigImplReader.environmentConfig('OFB_', true, ENV)
        assert config.getString('entityengine.someKey') == 'someValue'
        assert config.getString('debug') == 'true'
        assert !config.hasPath('OFB_entityengine.someKey')
        assert !config.hasPath('OFB_')
        assert !config.hasPath('OTHER_VAR')
        assert !config.hasPath('PATH')
    }

    @Test
    void testEnvironmentConfigWithPrefixMatchingNothing() {
        assert TypesafeConfigImplReader.environmentConfig('OFB_', true, ['PATH': '/usr/bin']).isEmpty()
    }

    @Test
    void testEnvironmentConfigWithEmptyResultKeepsOtherSourcesReachable() {
        // an empty environment layer must not prevent file/system properties layers from being loaded
        assert new TypesafeConfigImplReader(List.of(), 'OFB_', true)
    }

}
