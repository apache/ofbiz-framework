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
package org.apache.ofbiz.webapp;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletRequest;

import org.apache.ofbiz.base.component.ComponentConfig;
import org.apache.ofbiz.base.component.ComponentConfig.WebappInfo;
import org.apache.ofbiz.base.util.Assert;
import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.base.util.UtilXml.LocalErrorHandler;
import org.apache.ofbiz.base.util.UtilXml.LocalResolver;
import org.apache.ofbiz.base.util.cache.UtilCache;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.DelegatorFactory;
import org.apache.ofbiz.entity.GenericEntityException;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.entity.util.EntityQuery;
import org.apache.ofbiz.security.Security;
import org.apache.ofbiz.security.SecurityConfigurationException;
import org.apache.ofbiz.security.SecurityFactory;
import org.apache.ofbiz.service.LocalDispatcher;
import org.apache.ofbiz.service.ServiceContainer;
import org.apache.ofbiz.webapp.control.ControlServlet;
import org.apache.ofbiz.webapp.event.RequestBodyMapHandlerFactory;
import org.apache.tomcat.util.descriptor.DigesterFactory;
import org.apache.tomcat.util.descriptor.web.ServletDef;
import org.apache.tomcat.util.descriptor.web.WebRuleSet;
import org.apache.tomcat.util.descriptor.web.WebXml;
import org.apache.tomcat.util.digester.Digester;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Web application utilities.
 * <p>This class reuses some of the Tomcat/Catalina classes for convenience, but
 * OFBiz does not need to be running on Tomcat for this to work.</p>
 */
public final class WebAppUtil {

    private static final String MODULE = WebAppUtil.class.getName();
    public static final String CONTROL_MOUNT_POINT = "control";
    private static final Path WEB_APP_FILE_NAME = Paths.get("WEB-INF", "web.xml");
    private static final UtilCache<Path, WebXml> WEB_XML_CACHE = UtilCache.createUtilCache("webapp.WebXml");
    // matches the "id" field type's VARCHAR(20) column width used by the Tenant entity's primary key
    private static final Pattern TENANT_ID_PATTERN = Pattern.compile("[A-Za-z0-9_-]{1,20}");

    /**
     * Returns the control servlet path. The path consists of the web application's mount-point
     * specified in the <code>ofbiz-component.xml</code> file and the servlet mapping specified
     * in the web application's <code>web.xml</code> file.
     * @param webAppInfo
     * @throws IOException
     * @throws SAXException
     */
    public static String getControlServletPath(WebappInfo webAppInfo) throws IOException, SAXException {
        Assert.notNull("webAppInfo", webAppInfo);
        String servletMapping = null;
        WebXml webXml = getWebXml(webAppInfo);
        String servletName = getControlServletName(webXml);
        if (servletName != null) {
            // Catalina servlet mappings: key = url-pattern, value = servlet-name.
            for (Entry<String, String> entry : webXml.getServletMappings().entrySet()) {
                if (servletName.equals(entry.getValue())) {
                    servletMapping = entry.getKey();
                    break;
                }
            }
        }
        if (servletMapping == null) {
            Debug.logWarning("org.apache.ofbiz.webapp.control.ControlServlet mapping not found in "
                    + webAppInfo.location().resolve(WEB_APP_FILE_NAME), MODULE);
            return "";
        }
        servletMapping = servletMapping.replace("*", "");
        String servletPath = webAppInfo.getContextRoot().concat(servletMapping);
        return servletPath;
    }

    /**
     * Returns the name of the control servlet of a web application: the {@link ControlServlet} if there is one,
     * otherwise a servlet whose class extends it.
     * @param webXml the content of the <code>web.xml</code> file
     * @return the servlet name, or null if the web application has no control servlet
     */
    private static String getControlServletName(WebXml webXml) {
        for (ServletDef servletDef : webXml.getServlets().values()) {
            if (ControlServlet.class.getName().equals(servletDef.getServletClass())) {
                return servletDef.getServletName();
            }
        }
        for (ServletDef servletDef : webXml.getServlets().values()) {
            if (isControlServlet(servletDef.getServletClass())) {
                return servletDef.getServletName();
            }
        }
        return null;
    }

    private static boolean isControlServlet(String className) {
        // a servlet defined by a JSP file has no class
        if (className == null) {
            return false;
        }
        try {
            // the class is not initialized, because the servlet may never be used
            Class<?> servletClass = Class.forName(className, false, Thread.currentThread().getContextClassLoader());
            return ControlServlet.class.isAssignableFrom(servletClass);
        } catch (ClassNotFoundException | LinkageError e) {
            Debug.logWarning("Could not load the servlet class " + className + ": " + e, MODULE);
            return false;
        }
    }

    public static boolean isDistributable(WebappInfo appinfo) throws IOException, SAXException {
        WebXml webxml = getWebXml(appinfo);
        return webxml.isDistributable();
    }

    /**
     * Returns the <code>WebappInfo</code> instance associated to the specified web site ID.
     * Throws <code>IllegalArgumentException</code> if the web site ID was not found.
     * @param webSiteId
     * @throws IOException
     * @throws SAXException
     */
    public static WebappInfo getWebappInfoFromWebsiteId(String webSiteId) throws IOException, SAXException {
        Assert.notNull("webSiteId", webSiteId);
        for (WebappInfo webAppInfo : ComponentConfig.getAllWebappResourceInfos()) {
            if (webSiteId.equals(WebAppUtil.getWebSiteId(webAppInfo))) {
                return webAppInfo;
            }
        }
        throw new IllegalArgumentException("Web site ID '" + webSiteId + "' not found.");
    }

    /**
     * Returns the web site ID - as configured in the web application's <code>web.xml</code> file,
     * or <code>null</code> if no web site ID was found.
     * @param webAppInfo
     * @throws IOException
     * @throws SAXException
     */
    public static String getWebSiteId(WebappInfo webAppInfo) throws IOException, SAXException {
        Assert.notNull("webAppInfo", webAppInfo);
        WebXml webXml = getWebXml(webAppInfo);
        return webXml.getContextParams().get("webSiteId");
    }

    public static LocalDispatcher getDispatcher(ServletContext servletContext) {
        LocalDispatcher dispatcher = (LocalDispatcher) servletContext.getAttribute("dispatcher");
        if (dispatcher == null) {
            Delegator delegator = getDelegator(servletContext);
            dispatcher = makeWebappDispatcher(servletContext, delegator);
            servletContext.setAttribute("dispatcher", dispatcher);
        }
        return dispatcher;
    }

    public static void setAttributesFromRequestBody(ServletRequest request) {
        // read the body (for JSON requests) and set the parameters as attributes:
        Map<String, Object> requestBodyMap = null;
        try {
            requestBodyMap = RequestBodyMapHandlerFactory.extractMapFromRequestBody(request);
        } catch (IOException ioe) {
            Debug.logWarning(ioe, MODULE);
        }
        if (requestBodyMap != null) {
            ServletContext servletContext = request.getServletContext();
            Set<String> parameterNames = requestBodyMap.keySet();
            for (String parameterName: parameterNames) {
                // A request body is anonymous, attacker-controlled input. Never let it shadow a name
                // the webapp already exposes as a trusted, application-owned ServletContext attribute
                // (e.g. mainDecoratorLocation, set from web.xml at filter init) - doing so let an
                // unauthenticated JSON request redirect trusted widget/screen locations.
                if (servletContext.getAttribute(parameterName) != null) {
                    Debug.logWarning("Ignoring request body attribute [%s]: it shadows an existing"
                            + " ServletContext attribute of the same name", MODULE, parameterName);
                    continue;
                }
                request.setAttribute(parameterName, requestBodyMap.get(parameterName));
            }
        }
    }

    /** This method only sets up a dispatcher for the current webapp and passed in delegator, it does not save it to the ServletContext
     * or anywhere else, just returns it */
    public static LocalDispatcher makeWebappDispatcher(ServletContext servletContext, Delegator delegator) {
        if (delegator == null) {
            Debug.logError("[ContextFilter.init] ERROR: delegator not defined on "
                    + servletContext.getContextPath(), MODULE);
            return null;
        }
        // get the unique name of this dispatcher
        String dispatcherName = servletContext.getInitParameter("localDispatcherName");

        if (dispatcherName == null) {
            Debug.logError("[ContextFilter.init] No localDispatcherName specified in the web.xml file on "
                    + servletContext.getContextPath(), MODULE);
            dispatcherName = delegator.getDelegatorName();
        }

        LocalDispatcher dispatcher = ServiceContainer.getLocalDispatcher(dispatcherName, delegator);
        if (dispatcher == null) {
            Debug.logError("[ContextFilter.init] ERROR: dispatcher could not be initialized on "
                    + servletContext.getContextPath(), MODULE);
        }

        return dispatcher;
    }

    public static Delegator getDelegator(ServletContext servletContext) {
        Delegator delegator = (Delegator) servletContext.getAttribute("delegator");
        if (delegator == null) {
            String delegatorName = servletContext.getInitParameter("entityDelegatorName");

            if (UtilValidate.isEmpty(delegatorName)) {
                delegatorName = "default";
            }
            if (Debug.verboseOn()) {
                Debug.logVerbose("Setup Entity Engine Delegator with name " + delegatorName, MODULE);
            }
            delegator = DelegatorFactory.getDelegator(delegatorName);
            servletContext.setAttribute("delegator", delegator);
            if (delegator == null) {
                Debug.logError("[ContextFilter.init] ERROR: delegator factory returned null for delegatorName \"" + delegatorName + "\"", MODULE);
            }
        }
        return delegator;
    }

    /**
     * Returns true if the given tenant ID belongs to an enabled <code>Tenant</code> record, as looked up through
     * the given base (non-tenant-specific) delegator. Callers must check this before building a per-tenant
     * delegator name from request-supplied input, since {@link DelegatorFactory} caches every delegator name it is
     * asked for, including ones that fail to resolve.
     * @param baseDelegator
     * @param tenantId
     */
    public static boolean isValidTenantId(Delegator baseDelegator, String tenantId) {
        if (UtilValidate.isEmpty(tenantId) || !TENANT_ID_PATTERN.matcher(tenantId).matches()) {
            return false;
        }
        try {
            GenericValue tenant = EntityQuery.use(baseDelegator).from("Tenant").where("tenantId", tenantId).queryOne();
            return tenant != null && !"Y".equals(tenant.getString("disabled"));
        } catch (GenericEntityException e) {
            Debug.logError(e, "Error looking up tenant ID " + tenantId, MODULE);
            return false;
        }
    }

    public static Security getSecurity(ServletContext servletContext) {
        Security security = (Security) servletContext.getAttribute("security");
        if (security == null) {
            Delegator delegator = (Delegator) servletContext.getAttribute("delegator");

            if (delegator != null) {
                try {
                    security = SecurityFactory.getInstance(delegator);
                } catch (SecurityConfigurationException e) {
                    Debug.logError(e, "Unable to obtain an instance of the security object.", MODULE);
                }
            }
            servletContext.setAttribute("security", security);
            if (security == null) {
                Debug.logError("An invalid (null) Security object has been set in the servlet context.", MODULE);
            }
        }
        return security;
    }

    /**
     * Returns a <code>WebXml</code> instance that models the web application's <code>web.xml</code> file.
     * @param webAppInfo
     * @throws IOException
     * @throws SAXException
     */
    private static WebXml getWebXml(WebappInfo webAppInfo) throws IOException, SAXException {
        Assert.notNull("webAppInfo", webAppInfo);
        Path webXmlFileLocation = webAppInfo.location().resolve(WEB_APP_FILE_NAME);
        return parseWebXmlFile(webXmlFileLocation, true);
    }

    /**
     * Parses the specified <code>web.xml</code> file into a <code>WebXml</code> instance.
     * @param webXmlLocation
     * @param validate
     * @throws IOException
     * @throws SAXException
     */
    private static WebXml parseWebXmlFile(Path webXmlLocation, boolean validate) throws IOException, SAXException {
        Objects.requireNonNull(webXmlLocation, "webXmlFileLocation");
        WebXml result = WEB_XML_CACHE.get(webXmlLocation);
        if (result == null) {
            if (Files.notExists(webXmlLocation)) {
                throw new IllegalArgumentException(webXmlLocation + " does not exist.");
            }

            boolean namespaceAware = true;
            result = new WebXml();
            LocalResolver lr = new LocalResolver(new DefaultHandler());
            ErrorHandler handler = new LocalErrorHandler(webXmlLocation.toString(), lr);
            Digester digester = DigesterFactory.newDigester(validate, namespaceAware, new WebRuleSet(), false);
            digester.push(result);
            digester.setErrorHandler(handler);
            try (InputStream is = Files.newInputStream(webXmlLocation)) {
                InputSource iso = new InputSource(is);
                iso.setSystemId(webXmlLocation.toString());
                digester.parse(iso);
            } finally {
                digester.reset();
            }
            result = WEB_XML_CACHE.putIfAbsentAndGet(webXmlLocation, result);
        }
        return result;
    }

    private WebAppUtil() { }
}
