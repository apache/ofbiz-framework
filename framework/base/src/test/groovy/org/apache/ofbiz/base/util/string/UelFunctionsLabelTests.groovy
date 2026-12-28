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
package org.apache.ofbiz.base.util.string

import org.apache.ofbiz.base.util.UtilProperties
import org.junit.Test

/** Tests for {@link UelFunctions#label(String, String, Locale)}: only plain label resource names
 * (alphanumerics only, ending with "Labels") may be resolved from an EL expression, other resources
 * can hold secrets (keys, credentials) and must stay unreadable. */
class UelFunctionsLabelTests {

    @Test
    void utilLabelRefusesNonLabelResources() {
        // 'general' is a properties resource holding real values, not a label resource:
        // prove the value is readable through UtilProperties (it would leak without the restriction)...
        assert UtilProperties.getMessage('general', 'unique.instanceId', Locale.getDefault()) != 'unique.instanceId'
        // ...but util:label must not resolve it from an EL expression: the key is returned unchanged
        assert UelFunctions.label('general', 'unique.instanceId', Locale.getDefault()) == 'unique.instanceId'
        assert UelFunctions.label('security', 'unique.instanceId', Locale.getDefault()) == 'unique.instanceId'
        assert UelFunctions.label('passwords', 'unique.instanceId', Locale.getDefault()) == 'unique.instanceId'
    }

    @Test
    void utilLabelStillResolvesLabelResources() {
        // label resources (*Labels files) still resolve through util:label
        assert UelFunctions.label('CommonUiLabels', 'CommonBack', Locale.getDefault()) != 'CommonBack'
        assert UelFunctions.label('CommonEntityLabels', 'VisualTheme.description.RAINBOWSTONE_AMBER', Locale.getDefault()) !=
                'VisualTheme.description.RAINBOWSTONE_AMBER'
    }

    @Test
    void utilLabelRefusesNonAlphanumericResourceNames() {
        // path traversal, protocol prefixes, separators and file extensions must not smuggle another
        // resource in, even when the name ends with "Labels" (which the old check alone would allow)
        assert UelFunctions.label('../CommonUiLabels', 'CommonBack', Locale.getDefault()) == 'CommonBack'
        assert UelFunctions.label('component://common/config/CommonUiLabels', 'CommonBack', Locale.getDefault()) == 'CommonBack'
        assert UelFunctions.label('common/config/CommonUiLabels', 'CommonBack', Locale.getDefault()) == 'CommonBack'
        assert UelFunctions.label('CommonUiLabels.xml', 'CommonBack', Locale.getDefault()) == 'CommonBack'
        assert UelFunctions.label('Common UiLabels', 'CommonBack', Locale.getDefault()) == 'CommonBack'
        assert UelFunctions.label('CommonUiLabels;security', 'CommonBack', Locale.getDefault()) == 'CommonBack'
        assert UelFunctions.label('', 'CommonBack', Locale.getDefault()) == 'CommonBack'
    }
}
