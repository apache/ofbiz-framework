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
package org.apache.ofbiz.widget.model;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import javax.xml.parsers.ParserConfigurationException;
import org.apache.ofbiz.base.location.FlexibleLocation;
import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.FileUtil;
import org.apache.ofbiz.base.util.UtilProperties;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.base.util.UtilXml;
import org.apache.ofbiz.base.util.cache.UtilCache;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.GenericEntityException;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.entity.util.DelegatorProvider;
import org.apache.ofbiz.entity.util.EntityQuery;
import org.apache.ofbiz.service.GenericServiceException;
import org.apache.ofbiz.service.LocalDispatcher;
import org.apache.ofbiz.webapp.website.WebSiteWorker;
import org.apache.ofbiz.widget.renderer.VisualTheme;
import org.w3c.dom.Document;
import org.xml.sax.SAXException;


/**
 * Widget Theme Library - Theme factory class
 */
public final class ThemeFactory {

    private static final String MODULE = ThemeFactory.class.getName();

    /** Default visualThemeSetId used when the webapp does not declare the context-param "visualThemeSetId" in its web.xml */
    private static final String DEFAULT_VISUAL_THEME_SET_ID = "BACKOFFICE";

    private static final UtilCache<String, ModelTheme> THEME_LOCATION_CACHE =
            UtilCache.createUtilCache("widget.theme.locationResource", 0, 0, false);
    private static final UtilCache<String, VisualTheme> THEME_VISUAL_THEME_ID_CACHE =
            UtilCache.createUtilCache("widget.theme.idAndVisualTheme", 0, 0, false);
    private static volatile Set<String> themeTemplateLocations;

    private ThemeFactory() { }
    /**
     * From a w3c Document return the modelTheme instantiated
     * @param themeFileDoc
     * @return
     */
    private static ModelTheme readThemeDocument(Document themeFileDoc) {
        if (themeFileDoc != null) {
            // read document and construct ModelScreen for each screen element
            ModelTheme modelTheme = new ModelTheme(themeFileDoc.getDocumentElement());
            return modelTheme;
        }
        return null;
    }

    /**
     * Reload all VisualTheme in cache
     */
    private static void pullModelThemesFromXmlToCache() {
        try {
            List<File> xmlThemes = getThemeXmlFiles();
            for (File xmlTheme : xmlThemes) {
                ModelTheme modelTheme = getModelThemeFromLocation(xmlTheme.toURI().toURL().toString());
                if (modelTheme != null) {
                    for (String containsVisualThemeId : modelTheme.getVisualThemeIds()) {
                        THEME_VISUAL_THEME_ID_CACHE.put(containsVisualThemeId, modelTheme.getVisualTheme(containsVisualThemeId));
                    }
                }
            }
        } catch (IOException e) {
            Debug.logError("Impossible to initialize models themes in cache throw: " + e, MODULE);
        }
    }

    /**
     * Helper method for getThemeXmlFiles
     * @return
     * @throws IOException
     */
    private static List<File> checkForWidgetFolder(String folderPath) throws IOException {
        File folder = new File(folderPath);
        List<File> xmlThemes = new ArrayList<File>();
        if (folder.exists() && folder.isDirectory()) {
            File[] subFolders = folder.listFiles(File::isDirectory);

            if (subFolders != null) {
                for (File subFolder : subFolders) {
                    File widgetFolder = new File(subFolder, "widget");
                    if (widgetFolder.exists() && widgetFolder.isDirectory()) {
                        List<File> xmlPluginThemes = FileUtil.findXmlFiles(widgetFolder.getPath(), null, "theme", "widget-theme.xsd");
                        if (UtilValidate.isNotEmpty(xmlPluginThemes)) {
                            xmlThemes.addAll(xmlPluginThemes);
                        }
                    }
                }
            }
        }
        return xmlThemes;
    }

    /**
     * Scan all Theme.xml definition
     * @return
     * @throws IOException
     */
    public static List<File> getThemeXmlFiles() throws IOException {
        String ofbizHome = System.getProperty("ofbiz.home");
        String themeFolderPath = ofbizHome + "/themes";
        String pluginsFolderPath = ofbizHome + "/plugins";

        List<File> xmlThemes = checkForWidgetFolder(themeFolderPath);
        xmlThemes.addAll(checkForWidgetFolder(pluginsFolderPath));

        return xmlThemes;
    }

    /**
     * Returns the locations of the templates that the themes declare in their properties, such as their header, footer
     * and navigation bar. A header can open tags that the footer closes, so the widget renderer neither checks these
     * templates for unclosed tags nor draws a named border around them.
     * @return the template locations, as the Theme.xml files write them
     */
    public static Set<String> getThemeTemplateLocations() {
        Set<String> locations = themeTemplateLocations;
        if (locations == null) {
            synchronized (ThemeFactory.class) {
                locations = themeTemplateLocations;
                if (locations == null) {
                    locations = readThemeTemplateLocations();
                    themeTemplateLocations = locations;
                }
            }
        }
        return locations;
    }

    private static Set<String> readThemeTemplateLocations() {
        Set<String> locations = new HashSet<>();
        try {
            for (File xmlTheme : getThemeXmlFiles()) {
                ModelTheme modelTheme = getModelThemeFromLocation(xmlTheme.toURI().toURL().toString());
                if (modelTheme == null) {
                    continue;
                }
                for (Object value : modelTheme.getThemeResources().values()) {
                    if (value instanceof String location && location.startsWith("component://") && location.endsWith(".ftl")) {
                        locations.add(location);
                    }
                }
            }
        } catch (IOException e) {
            Debug.logError(e, "Impossible to read the template locations of the themes", MODULE);
        }
        return Collections.unmodifiableSet(locations);
    }

    /**
     * From a visualThemeId return the VisualTheme object corresponding in cache
     * If it's empty, reload the cache from all Theme definition
     * @param visualThemeId
     * @return
     */
    public static VisualTheme getVisualThemeFromId(String visualThemeId) {
        if (visualThemeId == null) {
            return null;
        }
        VisualTheme visualTheme = THEME_VISUAL_THEME_ID_CACHE.get(visualThemeId);
        if (visualTheme == null) {
            synchronized (ThemeFactory.class) {
                visualTheme = THEME_VISUAL_THEME_ID_CACHE.get(visualThemeId);
                if (visualTheme == null) {
                    pullModelThemesFromXmlToCache();
                }
                visualTheme = THEME_VISUAL_THEME_ID_CACHE.get(visualThemeId);
                if (visualTheme == null) {
                    Debug.logError("Impossible to resolve the modelTheme for the visualThemeId " + visualThemeId + ", Common is returned", MODULE);
                    return THEME_VISUAL_THEME_ID_CACHE.get("COMMON");
                }

            }
        }
        return visualTheme;
    }

    /**
     * From a theme file location, resolve the modelTheme related from the cache.
     * If empty, load the modeTheme definition and put it in cache
     * @param resourceName
     * @return
     */
    public static ModelTheme getModelThemeFromLocation(String resourceName) {
        ModelTheme modelTheme = THEME_LOCATION_CACHE.get(resourceName);
        if (modelTheme == null) {
            synchronized (ThemeFactory.class) {
                try {
                    modelTheme = THEME_LOCATION_CACHE.get(resourceName);
                    if (modelTheme == null) {
                        URL themeFileUrl = null;
                        themeFileUrl = FlexibleLocation.resolveLocation(resourceName);
                        if (themeFileUrl == null || UtilValidate.isUrlInStringAndDoesNotStartByComponentProtocol(themeFileUrl.toString())) {
                            throw new IllegalArgumentException("Could not resolve location to URL: " + resourceName);
                        }
                        Document themeFileDoc = UtilXml.readXmlDocument(themeFileUrl, true, true);
                        modelTheme = readThemeDocument(themeFileDoc);
                        THEME_LOCATION_CACHE.put(resourceName, modelTheme);
                    }
                } catch (IOException | ParserConfigurationException | SAXException e) {
                    Debug.logError("Impossible to resolve the theme from the resourceName " + resourceName, MODULE);
                }
            }
        }
        return modelTheme;
    }

    /**
     * Return all visual theme available corresponding to all entries on the entity VisualTheme who have linked to a modelTheme
     * @param delegator
     * @param visualThemeSetId
     * @return
     * @throws GenericEntityException
     */
    public static List<VisualTheme> getAvailableThemes(Delegator delegator, String visualThemeSetId) throws GenericEntityException {
        if (THEME_VISUAL_THEME_ID_CACHE.isEmpty()) {
            synchronized (ThemeFactory.class) {
                if (THEME_VISUAL_THEME_ID_CACHE.isEmpty()) {
                    pullModelThemesFromXmlToCache();
                }
            }
        }
        LinkedHashMap<String, VisualTheme> visualThemesMap = new LinkedHashMap<>();
        List<String> visualThemeIds = EntityQuery.use(delegator)
                .from("VisualTheme")
                .where("visualThemeSetId", visualThemeSetId)
                .distinct()
                .getFieldList("visualThemeId");
        for (String visualThemeId : visualThemeIds) {
            visualThemesMap.put(visualThemeId, THEME_VISUAL_THEME_ID_CACHE.get(visualThemeId));
        }
        return new ArrayList<>(visualThemesMap.values());
    }

    /**
     * Resolve the enabled VisualTheme with this find order.
     * The theme set (SETID) is resolved with this priority:
     * a. the visualThemeSetId of the WebSite matching the webSiteId potentially present in the request
     * b. the context-param "visualThemeSetId" declared by the webapp in its web.xml
     * c. default BACKOFFICE
     * Then, if a user is logged
     * 1. Check if present in session with key "visualTheme"
     * 2. Check the user preference "VISUAL_THEME_[SETID]>"
     * 3. Retro-compatibility: check the legacy global user preference "VISUAL_THEME"
     * If user isn't logged or visualTheme not found with logged user
     * 4. Check the theme flagged defaultInSet = Y in the webapp visualThemeSetId (fallback of the set)
     * 5. Check the general.properties VISUAL_THEME
     * 6. return COMMON
     * @param request
     * @return the visualTheme to use
     */
    public static VisualTheme resolveVisualTheme(HttpServletRequest request) {
        String visualThemeId = null;
        String visualThemeSetId = resolveVisualThemeSetId(request);
        if (request != null) {
            LocalDispatcher dispatcher = (LocalDispatcher) request.getAttribute("dispatcher");
            HttpSession session = request.getSession();

            //search on request only if a userLogin is present on session (otherwise this implied that the user isn't identify so wait
            GenericValue userLogin = session != null
                    ? (GenericValue) session.getAttribute("userLogin")
                    : null;
            if (userLogin != null && dispatcher != null) {
                VisualTheme visualTheme = (VisualTheme) session.getAttribute("visualTheme");
                if (visualTheme != null) {
                    return visualTheme;
                }

                //resolve on user pref scoped to the webapp theme set
                visualThemeId = getUserPreferenceValue(dispatcher, userLogin, "VISUAL_THEME_" + visualThemeSetId);
                if (UtilValidate.isEmpty(visualThemeId)) {
                    //retro-compatibility: fall back on the legacy global VISUAL_THEME preference
                    visualThemeId = getUserPreferenceValue(dispatcher, userLogin, "VISUAL_THEME");
                }
            }

            //resolve the fallback theme of the webapp theme set
            if (UtilValidate.isEmpty(visualThemeId)) {
                visualThemeId = getDefaultVisualThemeIdInSet(dispatcher, visualThemeSetId);
            }
        }

        //resolve from general properties
        if (UtilValidate.isEmpty(visualThemeId)) {
            visualThemeId = UtilProperties.getPropertyValue("general", "VISUAL_THEME", "COMMON");
        }
        return getVisualThemeFromId(visualThemeId);
    }

    /**
     * Return the userPrefValue of the given user preference for the userLogin, null if not set or on error.
     * @param dispatcher the dispatcher to use
     * @param userLogin the userLogin to read the preference for
     * @param userPrefTypeId the preference type to read
     * @return the userPrefValue, or null
     */
    private static String getUserPreferenceValue(LocalDispatcher dispatcher, GenericValue userLogin, String userPrefTypeId) {
        try {
            Map<String, Object> userPreferencesResult = dispatcher.runSync("getUserPreference",
                    Map.of("userLogin", userLogin, "userPrefTypeId", userPrefTypeId));
            return (String) userPreferencesResult.get("userPrefValue");
        } catch (GenericServiceException e) {
            Debug.logError("Impossible to resolve the user preference " + userPrefTypeId + " for " + userLogin.get("userLoginId"), MODULE);
            return null;
        }
    }

    private static String resolveVisualThemeSetId(HttpServletRequest request) {
        String visualThemeSetId = null;
        if (request != null) {
            GenericValue webSite = WebSiteWorker.getWebSite(request);
            if (webSite != null) {
                visualThemeSetId = webSite.getString("visualThemeSetId");
            }
            if (UtilValidate.isEmpty(visualThemeSetId)) {
                ServletContext servletContext = request.getServletContext();
                visualThemeSetId = servletContext != null ? servletContext.getInitParameter("visualThemeSetId") : null;
            }
        }
        return UtilValidate.isNotEmpty(visualThemeSetId)
                ? visualThemeSetId
                : DEFAULT_VISUAL_THEME_SET_ID;
    }

    /**
     * Return the visualThemeId flagged defaultInSet = Y in the given visualThemeSetId, null if none.
     * @param provider the delegatorProvider to use
     * @param visualThemeSetId the theme set to look into
     * @return the default visualThemeId of the set, or null
     */
    public static String getDefaultVisualThemeIdInSet(DelegatorProvider provider, String visualThemeSetId) {
        try {
            GenericValue defaultTheme = EntityQuery.use(provider)
                    .from("VisualTheme")
                    .where("visualThemeSetId", visualThemeSetId,
                            "defaultInSet", "Y")
                    .queryFirst();
            return defaultTheme != null
                    ? defaultTheme.getString("visualThemeId")
                    : null;
        } catch (GenericEntityException e) {
            Debug.logError("Impossible to resolve the default theme in set " + visualThemeSetId, MODULE);
            return null;
        }
    }
}
