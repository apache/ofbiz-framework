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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.apache.ofbiz.base.component.ComponentConfig;
import org.apache.ofbiz.base.start.Start;
import org.apache.ofbiz.base.util.cache.CachePolicy;
import org.apache.ofbiz.base.util.cache.UtilCache;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


public final class ComponentContainerTest {
    private static final Path ORDER_CONFIG = Paths.get("applications", "test-order", "config");
    private static final Path ACCOUNTING_CONFIG = Paths.get("applications", "test-accounting", "config");
    private static final Path[] CONFIGS = {ORDER_CONFIG, ACCOUNTING_CONFIG};

    private Path ofbizHome = Paths.get(ComponentContainerTest.class.getResource("testsdata").toURI())
            .toAbsolutePath().normalize();

    public ComponentContainerTest() throws URISyntaxException { }

    @BeforeEach
    public void setUp() throws IOException {
        cleanUp();
        for (Path cfg : CONFIGS) {
            Files.createDirectory(ofbizHome.resolve(cfg));
        }
    }

    @AfterEach
    public void cleanUp() throws IOException {
        for (Path cfg : CONFIGS) {
            Files.deleteIfExists(ofbizHome.resolve(cfg));
        }
        UtilCache.declare(List.of());
    }

    @Test
    public void testCheckDependencyForComponent() throws ContainerException {
        ComponentContainer containerObj = new ComponentContainer();
        containerObj.init("component-container", ofbizHome);

        // ComponentConfig's cache is a single JVM-wide static shared with the rest of the test
        // suite (e.g. the UEL bootstrap session listener also loads the real, ~90-component
        // project into it). Filter down to just this test's own fixture names so the assertion
        // stays a genuine, order-sensitive check of sortDependencies() - accounting depends on
        // order, so a correct topological sort must place test-order before test-accounting even
        // though alphabetical scan order would visit test-accounting first - regardless of
        // whatever else has been loaded into the shared cache by other tests in this JVM.
        List<String> loadedComponents = ComponentConfig.components()
                .map(ComponentConfig::getGlobalName)
                .filter(name -> name.equals("test-order") || name.equals("test-accounting"))
                .collect(Collectors.toList());
        assertEquals(Arrays.asList("test-order", "test-accounting"), loadedComponents);
    }

    @Test
    public void testCacheDeclarationsMergeInLoadOrder() throws ContainerException {
        ComponentContainer containerObj = new ComponentContainer();
        containerObj.init("component-container", ofbizHome);

        UtilCache<String, String> exact = UtilCache.createUtilCache("test.component.cache");
        assertEquals(2000L, exact.getExpireTime());
        assertEquals(CachePolicy.INVALIDATE, exact.getPolicy());
        assertEquals(Boolean.TRUE, exact.getUseSoftReference());
        assertEquals(10L, exact.getMaxSize());

        UtilCache<String, String> byPrefix = UtilCache.createUtilCache("test.component.other");
        assertEquals(10L, byPrefix.getMaxSize());
        assertEquals(0L, byPrefix.getExpireTime());
        // local by default
        assertEquals(CachePolicy.LOCAL, byPrefix.getPolicy());
    }

    @Test
    public void testEntityComponentIsRequired() {
        ComponentConfig entity = new ComponentConfig.Builder().globalName("entity").create();
        ComponentConfig order = new ComponentConfig.Builder().globalName("order").create();

        assertThrows(ContainerException.class, () ->
                ComponentContainer.checkEntityComponentLoaded(List.of(order), ofbizHome));
        assertDoesNotThrow(() -> ComponentContainer.checkEntityComponentLoaded(List.of(entity, order), ofbizHome));
    }

    @Test
    public void testStartupFailsWithoutFramework(@TempDir Path emptyHome) throws IOException, InterruptedException {
        // A separate JVM is needed because a failed startup ends the JVM, and its exit status is what matters here.
        Path output = emptyHome.resolve("output.log");
        Process process = new ProcessBuilder(Paths.get(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), "-Dofbiz.home=" + emptyHome, Start.class.getName())
                .directory(emptyHome.toFile())
                .redirectErrorStream(true)
                .redirectOutput(output.toFile())
                .start();
        try {
            assertTrue(process.waitFor(60, TimeUnit.SECONDS), "The startup did not end");
        } finally {
            process.destroyForcibly();
        }

        assertEquals(1, process.exitValue());
        assertTrue(Files.readString(output).contains("The entity component is missing, disabled or invalid"));
    }
}
