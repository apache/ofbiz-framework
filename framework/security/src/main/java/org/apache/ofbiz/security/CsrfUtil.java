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
package org.apache.ofbiz.security;

import java.net.MalformedURLException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.ws.rs.core.MultivaluedHashMap;

import org.apache.commons.lang.StringUtils;
import org.apache.cxf.jaxrs.model.URITemplate;
import org.apache.ofbiz.base.component.ComponentConfig;
import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.UtilGenerics;
import org.apache.ofbiz.base.util.UtilProperties;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.webapp.control.ConfigXMLReader;
import org.apache.ofbiz.webapp.control.RequestHandler;
import org.apache.ofbiz.webapp.control.RequestHandlerException;
import org.apache.ofbiz.webapp.control.RequestHandlerExceptionAllowExternalRequests;
import org.apache.ofbiz.webapp.control.WebAppConfigurationException;

/**
 * Generates, stores and checks the CSRF tokens of the web applications, using the {@link ICsrfDefenseStrategy}
 * set by the {@code csrf.defense.strategy} property. Non-AJAX requests carry a per-URI token in the parameter named
 * by {@code csrf.tokenName.nonAjax}; AJAX requests carry one per-session token in the {@code X-CSRF-Token} header.
 */
public final class CsrfUtil {

    private static final String MODULE = CsrfUtil.class.getName();
    private static String tokenNameNonAjax = UtilProperties.getPropertyValue("security", "csrf.tokenName.nonAjax", "csrf");
    private static ICsrfDefenseStrategy strategy;
    private static String strategyCanonicalName;
    private static int cacheSize = (int) Long.parseLong(UtilProperties.getPropertyValue("security", "csrf.cache.size", "5000"));
    private static LinkedHashMap<String, Map<String, Map<String, String>>> csrfTokenCache =
            new LinkedHashMap<String, Map<String, Map<String, String>>>() {
                private static final long serialVersionUID = 1L;
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Map<String, Map<String, String>>> eldest) {
                    return size() > cacheSize; // TODO use also csrf.cache.size here?
                }
            };

    private CsrfUtil() {
    }

    static {
        try {
            String className = UtilProperties.getPropertyValue("security", "csrf.defense.strategy",
                    NoCsrfDefenseStrategy.class.getCanonicalName());
            Class<? extends ICsrfDefenseStrategy> c =
                    Class.forName(className).asSubclass(
                            ICsrfDefenseStrategy.class);
            strategyCanonicalName = c.getCanonicalName();
            setStrategy(c.getConstructor().newInstance());
        } catch (Exception e) {
            Debug.logError(e, MODULE);
            setStrategy(new NoCsrfDefenseStrategy());
        }
    }

    /**
     * Returns the map of request URIs to CSRF tokens for the current visitor. Anonymous visitors get a map kept in
     * the {@code CSRF-Token} session attribute; logged-in users get a map per target web application, kept in a
     * static cache by {@code userLoginId} so that it is shared by all the user's sessions.
     * @param request the HTTP request whose session and {@code userLogin} are used
     * @param targetContextPath the context path of the web application the tokens are for, used only for logged-in
     *     users
     * @return the token map, created when missing
     */
    public static Map<String, String> getTokenMap(HttpServletRequest request, String targetContextPath) {

        HttpSession session = request.getSession();
        GenericValue userLogin = (GenericValue) session.getAttribute("userLogin");
        String userLoginId = userLogin == null ? null : userLogin.getString("userLoginId");

        if (UtilValidate.isEmpty(userLoginId)) {
            Map<String, String> tokenMap = UtilGenerics.cast(session.getAttribute("CSRF-Token"));
            if (tokenMap == null) {
                tokenMap = createTokenMap();
                session.setAttribute("CSRF-Token", tokenMap);
            }
            return tokenMap;
        }

        Map<String, Map<String, String>> userTokenMap = csrfTokenCache.computeIfAbsent(userLoginId, key -> new HashMap<>());
        return userTokenMap.computeIfAbsent(targetContextPath, key -> createTokenMap());
    }

    private static Map<String, String> createTokenMap() {
        return new LinkedHashMap<String, String>() {
            private static final long serialVersionUID = 1L;

            @Override
            protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                return size() > cacheSize;
            }
        };
    }

    private static String generateToken() {
        return getStrategy().generateToken();
    }

    /**
     * Reduce number of subfolder from request uri, if needed, before using it to generate CSRF token.
     * @param requestUri
     * @return
     */
    static String getRequestUriWithSubFolderLimit(String requestUri) {
        int limit = CsrfUtil.getStrategy().maxSubFolderInRequestUrlForTokenMapLookup(requestUri);
        if (limit < 1) {
            return requestUri;
        }
        while (StringUtils.countMatches(requestUri, "/") + 1 > limit) {
            requestUri = requestUri.substring(0, requestUri.lastIndexOf("/"));
        }
        return requestUri;
    }

    static String getRequestUriFromPath(String pathOrRequestUri) {
        String requestUri = pathOrRequestUri;
        // remove any query string
        if (requestUri.contains("?")) {
            // e.g. "/viewprofile?partyId=Company" to "/viewprofile"
            requestUri = requestUri.substring(0, requestUri.indexOf("?"));
        }
        String controlServletPart = "/control/"; // TODO remove with OFBIZ-11229
        if (requestUri.contains(controlServletPart)) {
            // e.g. "/webtools/control/userprofile" to "userprofile"
            requestUri = requestUri.substring(requestUri.indexOf(controlServletPart) + controlServletPart.length());
        }
        if (requestUri.startsWith("/")) {
            // e.g. "/userprofile" to "userprofile"
            requestUri = requestUri.substring(1);
        }
        if (requestUri.contains("#")) {
            // e.g. "view/entityref_main#org.apache.ofbiz.accounting.budget" to "view/entityref_main"
            requestUri = requestUri.substring(0, requestUri.indexOf("#"));
        }
        return requestUri;
    }

    /**
     * Generate CSRF token for non-ajax request if required and add it as key to token map in session When token map
     * size limit is reached, the eldest entry will be deleted each time a new entry is added. Token only generated for
     * up to 3 subfolders in the path so 'entity/find/Budget/0001' and 'entity/find/Budget/0002' should share the same
     * CSRF token.
     * @param request the HTTP request, used for the session token map and, for paths without {@code /control/}, the
     *     {@code requestMapMap} attribute
     * @param pathOrRequestUri the link path or request URI, possibly with a query string
     * @return csrf token, or an empty string when the request map needs no token or cannot be found
     */
    public static String generateTokenForNonAjax(HttpServletRequest request, String pathOrRequestUri) {
        if (UtilValidate.isEmpty(pathOrRequestUri) || pathOrRequestUri.startsWith("javascript")
                || pathOrRequestUri.startsWith("#")) {
            return "";
        }

        if (pathOrRequestUri.contains("&#x2f;")) {
            pathOrRequestUri = pathOrRequestUri.replace("&#x2f;", "/");
        }

        String requestUri = getRequestUriWithSubFolderLimit(getRequestUriFromPath(pathOrRequestUri));

        Map<String, String> tokenMap = null;

        ConfigXMLReader.RequestMap requestMap = null;
        // TODO when OFBIZ-11354 will be done this will need to be removed even if it should be OK as is
        if (pathOrRequestUri.contains("/control/")) {
            tokenMap = getTokenMap(request, "/" + RequestHandler.getRequestUri(pathOrRequestUri));
            requestMap = findRequestMap(pathOrRequestUri);
        } else {
            tokenMap = getTokenMap(request, request.getContextPath());
            Map<String, ConfigXMLReader.RequestMap> requestMapMap = UtilGenerics
                    .cast(request.getAttribute("requestMapMap"));
            requestMap = findRequestMap(requestMapMap, pathOrRequestUri);
        }
        if (requestMap == null) {
            if (!"org.apache.ofbiz.security.NoCsrfDefenseStrategy".equals(strategyCanonicalName)) {
                Debug.logWarning("Cannot find the corresponding request map for path: " + pathOrRequestUri, MODULE);
            }
        }
        String tokenValue = "";
        if (requestMap != null && requestMap.isSecurityCsrfToken()) {
            if (tokenMap.containsKey(requestUri)) {
                tokenValue = tokenMap.get(requestUri);
            } else {
                tokenValue = generateToken();
                tokenMap.put(requestUri, tokenValue);
            }
        }
        return tokenValue;
    }

    static ConfigXMLReader.RequestMap findRequestMap(String urlWithControlPath) {

        String requestUri = getRequestUriFromPath(urlWithControlPath);

        List<ComponentConfig.WebappInfo> webappInfos = ComponentConfig.getAllWebappResourceInfos().stream()
                .filter(line -> line.getContextRoot().contains(RequestHandler.getRequestUri(urlWithControlPath)))
                .collect(Collectors.toList());

        ConfigXMLReader.RequestMap requestMap = null;
        if (UtilValidate.isNotEmpty(webappInfos)) {
            try {
                if (StringUtils.countMatches(requestUri, "/") == 1) {
                    requestMap = ConfigXMLReader.getControllerConfig(webappInfos.get(0)).getRequestMapMap()
                            .get(requestUri.substring(0, requestUri.indexOf("/")));
                } else {
                    requestMap = ConfigXMLReader.getControllerConfig(webappInfos.get(0)).getRequestMapMap()
                            .get(requestUri);
                }
            } catch (WebAppConfigurationException | MalformedURLException e) {
                Debug.logError(e, MODULE);
            }
        }
        return requestMap;
    }

    static ConfigXMLReader.RequestMap findRequestMap(Map<String, ConfigXMLReader.RequestMap> requestMapMap,
            String urlWithoutControlPath) {
        String path = urlWithoutControlPath;
        if (urlWithoutControlPath.startsWith("/")) {
            path = urlWithoutControlPath.substring(1);
        }
        int charPos = path.indexOf("?");
        if (charPos != -1) {
            path = path.substring(0, charPos);
        }
        MultivaluedHashMap<String, String> vars = new MultivaluedHashMap<>();
        for (Map.Entry<String, ConfigXMLReader.RequestMap> entry : requestMapMap.entrySet()) {
            URITemplate uriTemplate = URITemplate.createExactTemplate(entry.getKey());
            // Check if current path the URI template exactly.
            if (uriTemplate.match(path, vars) && vars.getFirst(URITemplate.FINAL_MATCH_GROUP).equals("/")) {
                return entry.getValue();
            }
        }
        // the path could be request uri with orderride
        if (path.contains("/")) {
            return requestMapMap.get(path.substring(0, path.indexOf("/")));
        }
        return null;
    }

    /**
     * generate csrf token for AJAX and add it as value to token cache
     * @param request the HTTP request whose session holds the token in its {@code X-CSRF-Token} attribute
     * @return csrf token
     */
    public static String generateTokenForAjax(HttpServletRequest request) {
        HttpSession session = request.getSession();
        String tokenValue = (String) session.getAttribute("X-CSRF-Token");
        if (tokenValue == null) {
            tokenValue = generateToken();
            session.setAttribute("X-CSRF-Token", tokenValue);
        }
        return tokenValue;
    }

    /**
     * get csrf token for AJAX
     * @param session the HTTP session
     * @return csrf token
     */
    public static String getTokenForAjax(HttpSession session) {
        return (String) session.getAttribute("X-CSRF-Token");
    }

    /**
     * Sets the CSRF token parameter of a URL: an existing token parameter gets the new value, otherwise the parameter
     * is appended unless the token is empty.
     * @param link the URL, with or without a query string
     * @param csrfToken the token value
     * @return the URL with the token parameter
     */
    public static String addOrUpdateTokenInUrl(String link, String csrfToken) {
        if (link.contains(CsrfUtil.getTokenNameNonAjax())) {
            return link.replaceFirst("\\b" + CsrfUtil.getTokenNameNonAjax() + "=.*?(&|$)",
                    CsrfUtil.getTokenNameNonAjax() + "=" + csrfToken + "$1");
        } else if (!"".equals(csrfToken)) {
            if (link.contains("?")) {
                return link + "&" + CsrfUtil.getTokenNameNonAjax() + "=" + csrfToken;
            } else {
                return link + "?" + CsrfUtil.getTokenNameNonAjax() + "=" + csrfToken;
            }
        }
        return link;
    }

    /**
     * Sets the CSRF token parameter of a query string: an existing token parameter gets the new value, otherwise the
     * parameter is appended unless the token is empty. An empty query string becomes the token parameter alone.
     * @param link the query string, without the leading {@code ?}
     * @param csrfToken the token value
     * @return the query string with the token parameter
     */
    public static String addOrUpdateTokenInQueryString(String link, String csrfToken) {
        if (UtilValidate.isNotEmpty(link)) {
            if (link.contains(CsrfUtil.getTokenNameNonAjax())) {
                return link.replaceFirst("\\b" + CsrfUtil.getTokenNameNonAjax() + "=.*?(&|$)",
                        CsrfUtil.getTokenNameNonAjax() + "=" + csrfToken + "$1");
            } else {
                if (UtilValidate.isNotEmpty(csrfToken)) {
                    return link + "&" + CsrfUtil.getTokenNameNonAjax() + "=" + csrfToken;
                } else {
                    return link;
                }
            }
        } else {
            return CsrfUtil.getTokenNameNonAjax() + "=" + csrfToken;
        }
    }

    /**
     * Checks the CSRF token of a request. A non-GET AJAX request must send the session's AJAX token in the
     * {@code X-CSRF-Token} header, except for {@code /SetTimeZoneFromBrowser}. Any other request must send the token
     * of its URI in the non-AJAX token parameter; a matching token is removed from the token map unless the
     * strategy keeps it, and a missing or wrong one is passed to the strategy's
     * {@link ICsrfDefenseStrategy#invalidTokenResponse(String, HttpServletRequest)}.
     * @param request the HTTP request
     * @param path the request path, with or without a leading slash
     * @throws RequestHandlerException when the AJAX token is missing or wrong
     * @throws RequestHandlerExceptionAllowExternalRequests when the strategy rejects a missing or wrong non-AJAX token
     */
    public static void checkToken(HttpServletRequest request, String path)
            throws RequestHandlerException, RequestHandlerExceptionAllowExternalRequests {
        String csrfUtilPath = path;
        if (path.startsWith("/")) {
            csrfUtilPath = path.substring(1);
        }
        if ("XMLHttpRequest".equals(request.getHeader("X-Requested-With")) && !"GET".equals(request.getMethod())) {
            String csrfToken = request.getHeader("X-CSRF-Token");
            HttpSession session = request.getSession();
            if ((UtilValidate.isEmpty(csrfToken) || !csrfToken.equals(CsrfUtil.getTokenForAjax(session)))
                    && !"/SetTimeZoneFromBrowser".equals(request.getPathInfo())) { // TODO maybe this can be improved...
                throw new RequestHandlerException(
                        "Invalid or missing CSRF token for AJAX call to path '" + request.getPathInfo() + "'");
            }
        } else {
            Map<String, String> tokenMap = CsrfUtil.getTokenMap(request, request.getContextPath());
            String csrfToken = request.getParameter(CsrfUtil.getTokenNameNonAjax());
            String limitPath = getRequestUriWithSubFolderLimit(csrfUtilPath);
            if (UtilValidate.isNotEmpty(csrfToken) && tokenMap.containsKey(limitPath)
                    && csrfToken.equals(tokenMap.get(limitPath))) {
                if (!CsrfUtil.getStrategy().keepTokenAfterUse(csrfUtilPath, request.getMethod())) {
                    tokenMap.remove(limitPath);
                }
            } else {
                CsrfUtil.getStrategy().invalidTokenResponse(csrfUtilPath, request);
            }
        }
    }

    /**
     * Removes the logged-in user's token map for the session's web application from the token cache, and the user's
     * cache entry when no map is left. Called when a session is destroyed.
     * @param session the HTTP session, read for its {@code userLogin}
     */
    public static void cleanupTokenMap(HttpSession session) {
        GenericValue userLogin = (GenericValue) session.getAttribute("userLogin");
        String userLoginId = userLogin == null ? null : userLogin.getString("userLoginId");
        if (UtilValidate.isEmpty(userLoginId)) {
            return;
        }

        Map<String, Map<String, String>> userTokenMap = csrfTokenCache.get(userLoginId);
        if (userTokenMap == null) {
            return;
        }

        String contextPath = session.getServletContext().getContextPath();
        userTokenMap.remove(contextPath);
        if (userTokenMap.isEmpty()) {
            csrfTokenCache.remove(userLoginId);
        }
    }

    /**
     * {@return the name of the request parameter that carries the non-AJAX CSRF token}
     */
    public static String getTokenNameNonAjax() {
        return tokenNameNonAjax;
    }

    /**
     * Sets the name of the request parameter that carries the non-AJAX CSRF token.
     * @param tokenNameNonAjax the tokenNameNonAjax to set
     */
    public static void setTokenNameNonAjax(String tokenNameNonAjax) {
        CsrfUtil.tokenNameNonAjax = tokenNameNonAjax;
    }

    /**
     * {@return the CSRF defense strategy in use}
     */
    public static ICsrfDefenseStrategy getStrategy() {
        return strategy;
    }

    /**
     * Sets the CSRF defense strategy to use.
     * @param strategy the strategy to set
     */
    public static void setStrategy(ICsrfDefenseStrategy strategy) {
        CsrfUtil.strategy = strategy;
    }
}
