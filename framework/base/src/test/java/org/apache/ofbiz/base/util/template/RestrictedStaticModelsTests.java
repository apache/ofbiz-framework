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
package org.apache.ofbiz.base.util.template;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import freemarker.template.TemplateHashModel;
import freemarker.template.TemplateModelException;

public final class RestrictedStaticModelsTests {
    @TempDir
    private Path tempDir;

    @BeforeEach
    public void initialize() {
        System.setProperty("ofbiz.home", System.getProperty("user.dir"));
    }

    private URL componentWhitelist(String name, String content) throws IOException {
        return Files.writeString(tempDir.resolve(name), content, StandardCharsets.UTF_8).toUri().toURL();
    }

    private static TemplateHashModel getClass(RestrictedStaticModels models, String className) throws TemplateModelException {
        return (TemplateHashModel) models.get(className);
    }

    /**
     * The whitelists of the components add classes, and add members to the classes that other files list.
     */
    @Test
    public void componentWhitelistsAreJoined() throws Exception {
        TemplateHashModel delegate = FreeMarkerWorker.getDefaultOfbizWrapper().getStaticModels();
        RestrictedStaticModels models = RestrictedStaticModels.fromConfig(delegate, "freemarker-whitelist", List.of(
                componentWhitelist("first.properties", "java.lang.Integer = toBinaryString\njava.lang.Character = isDigit\n"),
                componentWhitelist("second.properties", "java.lang.Character = isLetter\n")));

        assertNotNull(getClass(models, "java.lang.Integer").get("parseInt"));
        assertNotNull(getClass(models, "java.lang.Integer").get("toBinaryString"));
        assertNotNull(getClass(models, "java.lang.Character").get("isDigit"));
        assertNotNull(getClass(models, "java.lang.Character").get("isLetter"));
        assertThrows(TemplateModelException.class, () -> getClass(models, "java.lang.Character").get("toChars"));
        assertThrows(TemplateModelException.class, () -> models.get("java.lang.System"));
    }

    /**
     * A component whitelist that cannot be read is skipped.
     */
    @Test
    public void missingComponentWhitelistIsSkipped() throws Exception {
        TemplateHashModel delegate = FreeMarkerWorker.getDefaultOfbizWrapper().getStaticModels();
        RestrictedStaticModels models = RestrictedStaticModels.fromConfig(delegate, "freemarker-whitelist",
                List.of(tempDir.resolve("missing.properties").toUri().toURL()));

        assertNotNull(getClass(models, "java.lang.Integer").get("parseInt"));
        assertThrows(TemplateModelException.class, () -> getClass(models, "java.lang.Integer").get("toBinaryString"));
    }
}
