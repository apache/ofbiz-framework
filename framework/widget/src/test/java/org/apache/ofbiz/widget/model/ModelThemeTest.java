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
package org.apache.ofbiz.widget.model;

import java.util.Arrays;
import java.util.Collections;

import org.apache.ofbiz.base.util.UtilXml;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

public final class ModelThemeTest {

    private static ModelTheme theme(String properties) throws Exception {
        String xml = "<theme name=\"Test\"><theme-properties>" + properties + "</theme-properties></theme>";
        Element themeElement = UtilXml.readXmlDocument(xml, false, true).getDocumentElement();
        return new ModelTheme(themeElement);
    }

    @Test
    public void testListEntriesAreAppendedInOrder() throws Exception {
        ModelTheme theme = theme("<property name=\"VT_HDR_JAVASCRIPT['add']\" value=\"/a.js\"/>"
                + "<property name=\"VT_HDR_JAVASCRIPT['add']\" value=\"/b.js\" id=\"b\"/>"
                + "<property name=\"VT_HDR_JAVASCRIPT[]\" value=\"/c.js\"/>");
        Assertions.assertEquals(Arrays.asList("/a.js", "/b.js", "/c.js"), theme.getProperty("VT_HDR_JAVASCRIPT"));
    }

    @Test
    public void testAnEntryWithTheSameIdIsReplacedAtItsPosition() throws Exception {
        ModelTheme theme = theme("<property name=\"VT_HDR_JAVASCRIPT['add']\" value=\"/a.js\" id=\"a\"/>"
                + "<property name=\"VT_HDR_JAVASCRIPT['add']\" value=\"/b.js\" id=\"b\"/>"
                + "<property name=\"VT_HDR_JAVASCRIPT['add']\" value=\"/a2.js\" id=\"a\"/>");
        Assertions.assertEquals(Arrays.asList("/a2.js", "/b.js"), theme.getProperty("VT_HDR_JAVASCRIPT"));
    }

    @Test
    public void testAnEntryWithAnEmptyValueIsRemoved() throws Exception {
        ModelTheme theme = theme("<property name=\"VT_STYLESHEET['add']\" value=\"/a.css\" id=\"a\"/>"
                + "<property name=\"VT_STYLESHEET['add']\" value=\"/b.css\" id=\"b\"/>"
                + "<property name=\"VT_STYLESHEET['add']\" value=\"\" id=\"a\"/>"
                + "<property name=\"VT_STYLESHEET['add']\" value=\"\" id=\"never-declared\"/>");
        Assertions.assertEquals(Collections.singletonList("/b.css"), theme.getProperty("VT_STYLESHEET"));
    }

    @Test
    public void testAnIdOnAPropertyThatIsNotAListIsIgnored() throws Exception {
        ModelTheme theme = theme("<property name=\"VT_HDR_TMPLT_LOC\" value=\"component://x/Header.ftl\" id=\"header\"/>");
        Assertions.assertEquals("component://x/Header.ftl", theme.getProperty("VT_HDR_TMPLT_LOC"));
    }
}
