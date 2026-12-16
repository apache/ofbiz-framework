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
package org.apache.ofbiz.webapp.control;

import com.auth0.jwt.JWT;
import com.auth0.jwt.interfaces.DecodedJWT;
import static org.apache.ofbiz.base.util.UtilGenerics.checkMap;

import java.math.BigInteger;
import java.security.cert.X509Certificate;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.jsp.PageContext;
import jakarta.transaction.Transaction;

import org.apache.http.HttpStatus;
import org.apache.ofbiz.base.component.ComponentConfig;
import org.apache.ofbiz.base.component.ComponentConfig.WebappInfo;
import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.GeneralException;
import org.apache.ofbiz.base.util.KeyStoreUtil;
import org.apache.ofbiz.base.util.StringUtil;
import org.apache.ofbiz.base.util.StringUtil.StringWrapper;
import org.apache.ofbiz.base.util.UtilCodec;
import org.apache.ofbiz.base.util.UtilDateTime;
import org.apache.ofbiz.base.util.UtilFormatOut;
import org.apache.ofbiz.base.util.UtilGenerics;
import org.apache.ofbiz.base.util.UtilHttp;
import org.apache.ofbiz.base.util.UtilMisc;
import org.apache.ofbiz.base.util.UtilProperties;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.DelegatorFactory;
import org.apache.ofbiz.entity.EntityCryptoException;
import org.apache.ofbiz.entity.GenericEntityException;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.entity.condition.EntityCondition;
import org.apache.ofbiz.entity.condition.EntityConditionList;
import org.apache.ofbiz.entity.condition.EntityOperator;
import org.apache.ofbiz.entity.model.ModelEntity;
import org.apache.ofbiz.entity.model.ModelField;
import org.apache.ofbiz.entity.serialize.XmlSerializer;
import org.apache.ofbiz.entity.transaction.GenericTransactionException;
import org.apache.ofbiz.entity.transaction.TransactionUtil;
import org.apache.ofbiz.entity.util.EntityCrypto;
import org.apache.ofbiz.entity.util.EntityQuery;
import org.apache.ofbiz.entity.util.EntityUtil;
import org.apache.ofbiz.entity.util.EntityUtilProperties;
import org.apache.ofbiz.security.Security;
import org.apache.ofbiz.security.SecurityConfigurationException;
import org.apache.ofbiz.security.SecurityFactory;
import org.apache.ofbiz.security.SecurityUtil;
import org.apache.ofbiz.security.login.AuthenticationContext;
import org.apache.ofbiz.security.login.MfaServices;
import org.apache.ofbiz.service.GenericServiceException;
import org.apache.ofbiz.service.LocalDispatcher;
import org.apache.ofbiz.service.ModelService;
import org.apache.ofbiz.service.ServiceUtil;
import org.apache.ofbiz.webapp.WebAppCache;
import org.apache.ofbiz.webapp.WebAppUtil;
import org.apache.ofbiz.webapp.stats.VisitHandler;
import org.apache.ofbiz.webapp.website.WebSiteProperties;
import org.apache.ofbiz.widget.model.ThemeFactory;

/**
 * Common Workers
 */
public final class LoginWorker {

    private static final String MODULE = LoginWorker.class.getName();
    private static final String RESOURCE = "SecurityextUiLabels";
    private static final String SEC_PROPERTIES = "security.properties";
    private static final String KEY_VALUE = UtilProperties.getPropertyValue(SEC_PROPERTIES, "login.secret_key_string");
    private static final WebAppCache WEBAPPS = WebAppCache.getShared();

    // Session attribute marking a session established from a password-reset token rather than a real login.
    // Such a session must never be treated as equivalent to a full login: checkLogin() confines it to the
    // small set of requests needed to complete the reset.
    private static final String PASSWORD_RESET_ONLY_SESSION_ATTR = "_PASSWORD_RESET_ONLY_";
    private static final Set<String> PASSWORD_RESET_ONLY_ALLOWED_REQUESTS = UtilMisc.toSet("passwordChange", "updatePassword", "logout");

    protected LoginWorker() { }

    public static StringWrapper makeLoginUrl(PageContext pageContext) {
        return makeLoginUrl(pageContext, "checkLogin");
    }
    public static StringWrapper makeLoginUrl(HttpServletRequest request) {
        return makeLoginUrl(request, "checkLogin");
    }
    public static StringWrapper makeLoginUrl(PageContext pageContext, String requestName) {
        return makeLoginUrl((HttpServletRequest) pageContext.getRequest(), requestName);
    }
    public static StringWrapper makeLoginUrl(HttpServletRequest request, String requestName) {
        Map<String, Object> urlParams = UtilHttp.getUrlOnlyParameterMap(request);
        String queryString = UtilHttp.urlEncodeArgs(urlParams);
        String currentView = UtilFormatOut.checkNull((String) request.getAttribute("_CURRENT_VIEW_"));

        String loginUrl = "/" + requestName;
        if ("login".equals(currentView)) {
            return StringUtil.wrapString(loginUrl);
        }
        if (UtilValidate.isNotEmpty(currentView)) {
            loginUrl += "/" + currentView;
        }
        if (UtilValidate.isNotEmpty(queryString)) {
            loginUrl += "?" + queryString;
        }

        return StringUtil.wrapString(loginUrl);
    }

    public static void setLoggedOut(String userLoginId, Delegator delegator) {
        if (UtilValidate.isEmpty(userLoginId)) {
            if (Debug.warningOn()) {
                Debug.logWarning("Called setLogged out with empty userLoginId", MODULE);
            }
        }

        Transaction parentTx = null;
        boolean beganTransaction = false;

        try {
            try {
                if (TransactionUtil.isTransactionInPlace()) {
                    parentTx = TransactionUtil.suspend();
                }
            } catch (GenericTransactionException e) {
                Debug.logError(e, "Cannot suspend current transaction: " + e.getMessage(), MODULE);
            }

            try {
                beganTransaction = TransactionUtil.begin();

                GenericValue userLogin = EntityQuery.use(delegator).from("UserLogin").where("userLoginId", userLoginId).queryOne();
                if (userLogin == null) {
                    Debug.logError("Could not find UserLogin record for setLoggedOut with userLoginId [" + userLoginId + "]", MODULE);
                } else {
                    userLogin.set("hasLoggedOut", "Y");
                    userLogin.store();
                }
            } catch (GenericEntityException e) {
                String errMsg = "Unable to set logged out flag on UserLogin";
                Debug.logError(e, errMsg, MODULE);
                try {
                    TransactionUtil.rollback(beganTransaction, errMsg, e);
                } catch (GenericTransactionException e2) {
                    Debug.logError(e2, "Could not rollback nested transaction: " + e.getMessage(), MODULE);
                }
            } finally {
                try {
                    TransactionUtil.commit(beganTransaction);
                } catch (GenericTransactionException e) {
                    Debug.logError(e, "Could not commit nested transaction: " + e.getMessage(), MODULE);
                }
            }
        } finally {
            // resume/restore parent transaction
            if (parentTx != null) {
                try {
                    TransactionUtil.resume(parentTx);
                    if (Debug.verboseOn()) {
                        Debug.logVerbose("Resumed the parent transaction.", MODULE);
                    }
                } catch (GenericTransactionException ite) {
                    Debug.logError(ite, "Cannot resume transaction: " + ite.getMessage(), MODULE);
                }
            }
        }
    }

    /**
     */
    public static GenericValue checkLogout(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession();
        GenericValue userLogin = (GenericValue) session.getAttribute("userLogin");

        // anonymous shoppers are not logged in
        if (userLogin != null && "anonymous".equals(userLogin.getString("userLoginId"))) {
            userLogin = null;
        }

        // user is logged in; check to see if they have globally logged out if not
        // check if they have permission for this login attempt; if not log them out
        if (userLogin != null) {
            List<Object> errorMessageList = UtilGenerics.cast(request.getAttribute("_ERROR_MESSAGE_LIST"));
            if (!hasBasePermission(userLogin, request) || isFlaggedLoggedOut(userLogin, userLogin.getDelegator())) {
                if (errorMessageList == null) {
                    errorMessageList = new LinkedList<>();
                    request.setAttribute("_ERROR_MESSAGE_LIST", errorMessageList);
                }
                errorMessageList.add("User does not have permission or is flagged as logged out");
                if (Debug.infoOn()) {
                    Debug.logInfo("User does not have permission or is flagged as logged out", MODULE);
                }
                doBasicLogout(userLogin, request, response);
                userLogin = null;
            }
        }
        return userLogin;
    }

    /**
     * Return the active {@link GenericValue} of a current impersonation UserLoginHistory of current userLogin session,
     * only if not the impersonator himself.
     * @param request The HTTP request object for the current JSP or Servlet request.
     * @param response The HTTP response object for the current JSP or Servlet request.
     * @return GenericValue
     */
    public static GenericValue checkImpersonationInProcess(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession();
        GenericValue userLogin = (GenericValue) session.getAttribute("userLogin");
        GenericValue originUserLogin = (GenericValue) session.getAttribute("originUserLogin");

        //if originUserLogin is present, it is the impersonator session
        if (originUserLogin != null) {
            return null;
        }

        //Check the existence of an enabled impersonation visit
        GenericValue userLoginHistory = null;
        if (userLogin != null) {
            try {
                userLoginHistory = EntityQuery.use(userLogin.getDelegator())
                        .from("UserLoginHistory")
                        .where(EntityCondition.makeCondition("userLoginId", userLogin.get("userLoginId")),
                                EntityCondition.makeCondition("originUserLoginId", EntityOperator.NOT_EQUAL, null))
                        .filterByDate()
                        .queryFirst();
            } catch (GenericEntityException e) {
                Debug.logError(e, "impossible to resolve userLogin history", MODULE);
            }
        }
        if (userLoginHistory != null) {
            List<Object> errorMessageList = UtilGenerics.cast(request.getAttribute("_ERROR_MESSAGE_LIST"));
            if (errorMessageList == null) {
                errorMessageList = new LinkedList<>();
                request.setAttribute("_ERROR_MESSAGE_LIST_", errorMessageList);
            }
            HashMap<String, Object> messageMap = new HashMap<>();
            messageMap.putAll(userLoginHistory.getAllFields());
            String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.impersonation_in_process", messageMap, UtilHttp.getLocale(request));
            errorMessageList.add(errMsg);
        }
        return userLoginHistory;
    }

    /** This WebEvent allows for java 'services' to hook into the login path.
     * This method loads all instances of {@link LoginCheck}, and calls the
     * {@link LoginCheck#associate} method.  The first implementation to return
     * a non-null value gets that value returned to the caller.  Returning
     * "none" will abort processing, while anything else gets looked up in
     * outer view dispatch.  This event is called when the current request
     * needs to have a validly logged in user; it is a wrapper around {@link
     * #checkLogin}.
     * @param request The HTTP request object for the current JSP or Servlet request.
     * @param response The HTTP response object for the current JSP or Servlet request.
     * @return String
     */
    public static String extensionCheckLogin(HttpServletRequest request, HttpServletResponse response) {
        for (LoginCheck check: ServiceLoader.load(LoginCheck.class)) {
            if (!check.isEnabled()) {
                continue;
            }
            String result = check.associate(request, response);
            if (result != null) {
                return result;
            }
        }
        return checkLogin(request, response);
    }

    /** This WebEvent allows for java 'services' to hook into the login path.
     * This method loads all instances of {@link LoginCheck}, and calls the
     * {@link LoginCheck#check} method.  The first implementation to return
     * a non-null value gets that value returned to the caller.  Returning
     * "none" will abort processing, while anything else gets looked up in
     * outer view dispatch; for preprocessors, only "success" makes sense.
     * @param request The HTTP request object for the current JSP or Servlet request.
     * @param response The HTTP response object for the current JSP or Servlet request.
     * @return String
     */
    public static String extensionConnectLogin(HttpServletRequest request, HttpServletResponse response) {
        for (LoginCheck check: ServiceLoader.load(LoginCheck.class)) {
            if (!check.isEnabled()) {
                continue;
            }
            String result = check.check(request, response);
            if (result != null) {
                return result;
            }
        }
        return "success";
    }

    /**
     * An HTTP WebEvent handler that checks to see is a userLogin is logged in.
     * If not, the user is forwarded to the login page.
     * @param request The HTTP request object for the current JSP or Servlet request.
     * @param response The HTTP response object for the current JSP or Servlet request.
     * @return String
     */
    public static String checkLogin(HttpServletRequest request, HttpServletResponse response) {
        GenericValue userLogin = checkLogout(request, response);
        // have to reget this because the old session object will be invalid
        HttpSession session = request.getSession();

        String username = null;
        String password = null;
        String token = null;

        if (userLogin == null) {
            // check parameters
            username = request.getParameter("USERNAME");
            password = request.getParameter("PASSWORD");
            token = request.getParameter("TOKEN");
            // check session attributes
            if (UtilValidate.isEmpty(username)) username = (String) session.getAttribute("USERNAME");
            if (UtilValidate.isEmpty(password)) password = (String) session.getAttribute("PASSWORD");
            if (UtilValidate.isEmpty(token)) token = (String) session.getAttribute("TOKEN");

            // in this condition log them in if not already; if not logged in or can't log in, save parameters and return error
            // a user forced to change their password must not reach any protected endpoint
            String loginResult = null;
            if (UtilValidate.isNotEmpty(username)
                    && (UtilValidate.isNotEmpty(password) || UtilValidate.isNotEmpty(token))) {
                loginResult = login(request, response);
                if (List.of("authFactorRequired", "authFactorEnrollmentRequired", "requirePasswordChange").contains(loginResult)) {
                    return loginResult;
                }
            }
            if (UtilValidate.isEmpty(username)
                    || (UtilValidate.isEmpty(password) && UtilValidate.isEmpty(token))
                    || "error".equals(loginResult)) {

                // make sure this attribute is not in the request; this avoids infinite recursion when a login by less stringent criteria
                // (like not checkout the hasLoggedOut field) passes; this is not a normal circumstance but can happen with custom code or in
                // funny error situations when the userLogin service gets the userLogin object but runs into another problem and fails to
                // return an error
                request.removeAttribute("_LOGIN_PASSED_");

                // keep the previous request name in the session if the requestUri is auth
                // not a common request
                // not an ajax call
                // and without event
                if (!RequestHandler.isCommonRequest(request) && !UtilHttp.isAjaxCall(request)
                        && RequestHandler.isSecurityAuthRequest(request)
                        && !RequestHandler.isRequestWithEvent(request)) {
                    session.setAttribute("_PREVIOUS_REQUEST_", UtilCodec.sanitizeUri(request.getPathInfo()));

                    // NOTE: not using the old _PREVIOUS_PARAMS_ attribute at all because it was a security hole as it was used to put data in
                    // the URL (never encrypted) that was originally in a form field that may have been encrypted
                    // keep 2 maps: one for URL parameters and one for form parameters
                    Map<String, Object> urlParams = UtilHttp.getUrlOnlyParameterMap(request);
                    if (UtilValidate.isNotEmpty(urlParams)) {
                        session.setAttribute("_PREVIOUS_PARAM_MAP_URL_", urlParams);
                    }
                    Predicate<String> isUrlParam = urlParams.keySet()::contains;
                    Map<String, Object> formParams = UtilHttp.getParameterMap(request, isUrlParam.negate());
                    if (UtilValidate.isNotEmpty(formParams)) {
                        session.setAttribute("_PREVIOUS_PARAM_MAP_FORM_", formParams);
                    }
                }
                response.setStatus(HttpStatus.SC_UNAUTHORIZED);
                return "error";
            }
        }

        // a session established from a password-reset token must never be treated as equivalent to a full
        // login: confine it to the small set of requests needed to complete the reset, each rendering its own
        // view, so a view name appended to the request path is refused as well
        String pathInfo = request.getPathInfo();
        if ("Y".equals(session.getAttribute(PASSWORD_RESET_ONLY_SESSION_ATTR))
                && (!PASSWORD_RESET_ONLY_ALLOWED_REQUESTS.contains(RequestHandler.getRequestUri(pathInfo))
                        || RequestHandler.getOverrideViewUri(pathInfo) != null)) {
            response.setStatus(HttpStatus.SC_UNAUTHORIZED);
            return "error";
        }

        //Allow loggingOut when impersonated
        boolean isLoggingOut = "logout".equals(RequestHandler.getRequestUri(request.getPathInfo()));
        //Check if the user has an impersonation in process
        boolean authoriseLoginDuringImpersonate = EntityUtilProperties.propertyValueEquals("security",
                "security.login.authorised.during.impersonate", "true");
        if (!isLoggingOut && !authoriseLoginDuringImpersonate && checkImpersonationInProcess(request, response) != null) {
            //remove error message that will be displayed in impersonated status screen
            request.removeAttribute("_ERROR_MESSAGE_LIST_");
            return "impersonated";
        }

        return "success";
    }

    /**
     * An HTTP WebEvent handler that logs in a userLogin. This should run before the security check.
     * @param request The HTTP request object for the current JSP or Servlet request.
     * @param response The HTTP response object for the current JSP or Servlet request.
     * @return Return a boolean which specifies whether or not the calling Servlet or
     *         JSP should generate its own content. This allows an event to override the default content.
     */
    public static String login(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession();
        // Prevent session fixation by making Tomcat generate a new jsessionId (ultimately put in cookie).
        if (!session.isNew()) {  // Only do when really signing in.
            request.changeSessionId();
        }
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        String username = request.getParameter("USERNAME");
        String password = request.getParameter("PASSWORD");
        String token = request.getParameter("TOKEN");
        String forgotPwdFlag = request.getParameter("forgotPwdFlag");

        // password decryption
        EntityCrypto entityDeCrypto = null;
        try {
            entityDeCrypto = new EntityCrypto(delegator, null);
        } catch (EntityCryptoException e1) {
            Debug.logError(e1.getMessage(), MODULE);
        }
        if (entityDeCrypto != null && "true".equals(forgotPwdFlag)) {
            try {
                Object decryptedPwd = entityDeCrypto.decrypt(KEY_VALUE, ModelField.EncryptMethod.TRUE, password);
                password = decryptedPwd.toString();
            } catch (GeneralException e) {
                Debug.logError(e, "Current Password Decryption failed", MODULE);
            }
        }

        if (UtilValidate.isEmpty(username)) username = (String) session.getAttribute("USERNAME");
        if (UtilValidate.isEmpty(password)) password = (String) session.getAttribute("PASSWORD");
        if (UtilValidate.isEmpty(token)) token = (String) session.getAttribute("TOKEN");

        // allow a username and/or password in a request attribute to override the request parameter or the session attribute;
        // this way a preprocessor can play with these a bit...
        if (UtilValidate.isNotEmpty(request.getAttribute("USERNAME"))) {
            username = (String) request.getAttribute("USERNAME");
        }
        if (UtilValidate.isNotEmpty(request.getAttribute("PASSWORD"))) {
            password = (String) request.getAttribute("PASSWORD");
        }
        if (UtilValidate.isNotEmpty(request.getAttribute("TOKEN"))) {
            token = (String) request.getAttribute("TOKEN");
        }

        List<String> unpwErrMsgList = new LinkedList<>();
        if (UtilValidate.isEmpty(username)) {
            unpwErrMsgList.add(UtilProperties.getMessage(RESOURCE, "loginevents.username_was_empty_reenter", UtilHttp.getLocale(request)));
        }
        if (UtilValidate.isEmpty(password) && UtilValidate.isEmpty(token)) {
            unpwErrMsgList.add(UtilProperties.getMessage(RESOURCE, "loginevents.password_was_empty_reenter", UtilHttp.getLocale(request)));
        }
        if (!unpwErrMsgList.isEmpty()) {
            request.setAttribute("_ERROR_MESSAGE_LIST_", unpwErrMsgList);
            return "error";
        }

        boolean setupNewDelegatorEtc = false;

        LocalDispatcher dispatcher = (LocalDispatcher) request.getAttribute("dispatcher");
        ServletContext servletContext = session.getServletContext();

        // if a tenantId was passed in, see if the userLoginId is associated with that tenantId
        // (can use any delegator for this, entity is not tenant-specific)
        String tenantId = request.getParameter("userTenantId");
        // Align with ContextFilter: when this request already carries a resolved userTenantId
        // attribute (for example from a hostname mapped to a tenant), that value wins over a
        // conflicting request parameter, so both components authenticate against the same tenant.
        String requestTenantId = (String) request.getAttribute("userTenantId");
        if (UtilValidate.isNotEmpty(requestTenantId)) {
            tenantId = requestTenantId;
        }
        if (UtilValidate.isNotEmpty(tenantId)) {
            // see if we need to activate a tenant delegator, only do if the current delegatorName has a hash symbol in it,
            // and if the passed in tenantId doesn't match the one in the delegatorName
            String oldDelegatorName = delegator.getDelegatorName();
            int delegatorNameHashIndex = oldDelegatorName.indexOf('#');
            String currentDelegatorTenantId = null;
            if (delegatorNameHashIndex > 0) {
                currentDelegatorTenantId = oldDelegatorName.substring(delegatorNameHashIndex + 1);
                if (currentDelegatorTenantId != null) currentDelegatorTenantId = currentDelegatorTenantId.trim();
            }

            if (delegatorNameHashIndex == -1 || (currentDelegatorTenantId != null && !tenantId.equals(currentDelegatorTenantId))) {
                // make that tenant active, setup a new delegator and a new dispatcher
                String delegatorName = delegator.getDelegatorBaseName() + "#" + tenantId;
                Delegator baseDelegator = DelegatorFactory.getDelegator(delegator.getDelegatorBaseName());

                try {
                    if (!WebAppUtil.isValidTenantId(baseDelegator, tenantId)) {
                        throw new NullPointerException("Tenant [" + tenantId + "] not found");
                    }
                    // after this line the delegator is replaced with the new per-tenant delegator
                    delegator = DelegatorFactory.getDelegator(delegatorName);
                    dispatcher = WebAppUtil.makeWebappDispatcher(servletContext, delegator);
                } catch (NullPointerException e) {
                    Debug.logError(e, "Error getting tenant delegator", MODULE);
                    Map<String, String> messageMap = UtilMisc.toMap("errorMessage", "Tenant [" + tenantId + "]  not found...");
                    String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.following_error_occurred_during_login",
                            messageMap, UtilHttp.getLocale(request));
                    request.setAttribute("_ERROR_MESSAGE_", errMsg);
                    return "error";
                }

                // NOTE: these will be local for now and set in the request and session later, after we've verified that the user
                setupNewDelegatorEtc = true;
            }
        } else {
            // Set default delegator
            if (Debug.infoOn()) {
                Debug.logInfo("Setting default delegator", MODULE);
            }
            String delegatorName = delegator.getDelegatorBaseName();
            try {
                // after this line the delegator is replaced with default delegator
                delegator = DelegatorFactory.getDelegator(delegatorName);
                dispatcher = WebAppUtil.makeWebappDispatcher(servletContext, delegator);
            } catch (NullPointerException e) {
                Debug.logError(e, "Error getting default delegator", MODULE);
                Map<String, String> messageMap = UtilMisc.toMap("errorMessage", "Error getting default delegator");
                String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.following_error_occurred_during_login",
                        messageMap, UtilHttp.getLocale(request));
                request.setAttribute("_ERROR_MESSAGE_", errMsg);
                return "error";
            }
            setupNewDelegatorEtc = true;
        }

        Map<String, Object> result = null;
        // Normalize the same way LoginServices.userLogin() normalizes it before looking the account up,
        // so an enrolled account is still recognized here regardless of letter case: with the switch off,
        // a typed username differing only in case from the stored userLoginId (e.g. "ADMIN" for a stored
        // "admin" with username.lowercase=true) otherwise missed its factor here and fell through to the
        // non-MFA login path even though the account has one enrolled.
        String usernameForMfaCheck = "true".equalsIgnoreCase(
                EntityUtilProperties.getPropertyValue("security", "username.lowercase", delegator))
                ? username.toLowerCase(Locale.getDefault())
                : username;
        boolean mfaEnabled = Boolean.parseBoolean(EntityUtilProperties.getPropertyValue("security",
                "security.login.authFactor.enable", "false", delegator))
                || MfaServices.hasActiveFactor(delegator, usernameForMfaCheck);
        try {
            // get the visit id to pass to the login service for history
            String visitId = VisitHandler.getVisitId(session);
            if (mfaEnabled) {
                result = dispatcher.runSync("userLoginMfaPending", UtilMisc.toMap(
                        "username", username, "password", password, "token", token,
                        "visitId", visitId, "locale", UtilHttp.getLocale(request), "request", request));
            } else {
                result = dispatcher.runSync("userLogin", UtilMisc.toMap(
                        "login.username", username, "login.password", password, "login.token", token,
                        "visitId", visitId, "locale", UtilHttp.getLocale(request), "request", request));
            }
        } catch (GenericServiceException e) {
            Debug.logError(e, "Error calling userLogin service", MODULE);
            Map<String, String> messageMap = UtilMisc.toMap("errorMessage", e.getMessage());
            String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.following_error_occurred_during_login",
                    messageMap, UtilHttp.getLocale(request));
            request.setAttribute("_ERROR_MESSAGE_", errMsg);
            return "error";
        }

        if (ModelService.RESPOND_SUCCESS.equals(result.get(ModelService.RESPONSE_MESSAGE))) {
            GenericValue userLogin = (GenericValue) result.get("userLogin");
            // a session established with a password-reset token must be confined to completing that reset;
            // see the allow-list enforced in checkLogin()
            boolean passwordResetOnly = "Y".equals(result.get("passwordResetOnly"));
            if (passwordResetOnly) {
                session.setAttribute(PASSWORD_RESET_ONLY_SESSION_ATTR, "Y");
            }
            if (mfaEnabled) {
                if (setupNewDelegatorEtc) {
                    setWebContextObjects(request, response, delegator, dispatcher);
                    setupNewDelegatorEtc = false;
                }
                Map<String, Object> policyResult;
                try {
                    policyResult = dispatcher.runSync("isUserLoginMfaRequired",
                            UtilMisc.toMap("userLoginId", userLogin.getString("userLoginId")));
                } catch (GenericServiceException e) {
                    Debug.logError(e, "Unable to evaluate MFA policy", MODULE);
                    request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_complete_login",
                            UtilHttp.getLocale(request)));
                    return "error";
                }
                if (ServiceUtil.isError(policyResult)) {
                    request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_complete_login",
                            UtilHttp.getLocale(request)));
                    return "error";
                }
                if (Boolean.TRUE.equals(policyResult.get("required"))) {
                    Map<String, Object> challengeResult;
                    try {
                        challengeResult = dispatcher.runSync("createUserLoginMfaChallenge",
                                UtilMisc.toMap("userLogin", userLogin, "request", request));
                    } catch (GenericServiceException e) {
                        Debug.logError(e, "Unable to start MFA challenge", MODULE);
                        request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_complete_login",
                                UtilHttp.getLocale(request)));
                        return "error";
                    }
                    if (ServiceUtil.isError(challengeResult) || !Boolean.TRUE.equals(challengeResult.get("required"))) {
                        request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_complete_login",
                                UtilHttp.getLocale(request)));
                        return "error";
                    }
                    // a new primary login never inherits fields stashed by an earlier, abandoned attempt
                    MfaServices.takePendingMfaReplay(session);
                    // This same submission already carries a requested password change (the
                    // requirePasswordChange form reposts USERNAME/PASSWORD/newPassword/newPasswordVerify to
                    // this same login event, since it is the only endpoint common to every webapp). Stash
                    // those fields now so completeVerifiedMfaLogin can actually apply the change once this
                    // challenge is verified -- otherwise the change is silently dropped and the form keeps
                    // reappearing, since this early return never reaches the password-update code below.
                    if ((passwordResetOnly || "Y".equals(userLogin.getString("requirePasswordChange")))
                            && UtilValidate.isNotEmpty(request.getParameter("newPassword"))
                            && UtilValidate.isNotEmpty(request.getParameter("newPasswordVerify"))) {
                        MfaServices.stashPendingMfaReplay(request, "updatePasswordDuringLogin");
                    }
                    if (Boolean.TRUE.equals(challengeResult.get("mustEnroll"))) {
                        return "authFactorEnrollmentRequired";
                    }
                    return "authFactorRequired";
                }
                session.setAttribute(MfaServices.PENDING_USER, userLogin.getString("userLoginId"));
                session.setAttribute(MfaServices.PRIMARY_VERIFIED, Boolean.TRUE);
                try {
                    result = dispatcher.runSync("completeUserLoginMfa", UtilMisc.toMap("request", request));
                } catch (GenericServiceException e) {
                    session.removeAttribute(MfaServices.PENDING_USER);
                    session.removeAttribute(MfaServices.PRIMARY_VERIFIED);
                    Debug.logError(e, "Unable to finalize login", MODULE);
                    request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_complete_login",
                            UtilHttp.getLocale(request)));
                    return "error";
                }
                if (ServiceUtil.isError(result)) {
                    session.removeAttribute(MfaServices.PENDING_USER);
                    session.removeAttribute(MfaServices.PRIMARY_VERIFIED);
                    request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_complete_login",
                            UtilHttp.getLocale(request)));
                    return "error";
                }
                userLogin = (GenericValue) result.get("userLogin");
            }
            String passwordChangeError = applyRequestedPasswordChange(request, session, dispatcher, userLogin, passwordResetOnly,
                    username, password, token, request.getParameter("newPassword"), request.getParameter("newPasswordVerify"));
            if (passwordChangeError != null) {
                return passwordChangeError;
            }
            if (setupNewDelegatorEtc) {
                // now set the delegator and dispatcher in a bunch of places just in case they were changed
                setWebContextObjects(request, response, delegator, dispatcher);
            }

            // check to see if a password change is required for the user
            Map<String, Object> userLoginSession = checkMap(result.get("userLoginSession"), String.class, Object.class);
            if ("Y".equals(session.getAttribute(PASSWORD_RESET_ONLY_SESSION_ATTR))) {
                // establish only the minimal session identity needed to complete the reset; skip the
                // remember-me cookies and after-login events a full login would otherwise trigger
                doBasicLogin(userLogin, request, response);
                return "requirePasswordChange";
            }
            if (userLogin != null && "Y".equals(userLogin.getString("requirePasswordChange"))) {
                return "requirePasswordChange";
            }
            String autoChangePassword = EntityUtilProperties.getPropertyValue("security", "user.auto.change.password.enable", "false", delegator);
            if ("true".equalsIgnoreCase(autoChangePassword)) {
                if ("requirePasswordChange".equals(autoChangePassword(request, response))) {
                    return "requirePasswordChange";
                }
            }

            // check on JavaScriptEnabled
            String javaScriptEnabled = "N".equals(request.getParameter("JavaScriptEnabled"))
                    ? "N" : "Y";
            try {
                dispatcher.runSync("setUserPreference", UtilMisc.toMap("userPrefTypeId", "javaScriptEnabled", "userPrefGroupTypeId",
                        "GLOBAL_PREFERENCES", "userPrefValue", javaScriptEnabled, "userLogin", userLogin));
            } catch (GenericServiceException e) {
                Debug.logError(e, "Error setting user preference", MODULE);
            }
            // finally do the main login routine to set everything else up in the session, etc
            return doMainLogin(request, response, userLogin, userLoginSession);
        } else {
            Map<String, String> messageMap = UtilMisc.toMap("errorMessage", (String) result.get(ModelService.ERROR_MESSAGE));
            String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.following_error_occurred_during_login",
                    messageMap, UtilHttp.getLocale(request));
            request.setAttribute("_ERROR_MESSAGE_", errMsg);
            return "error";
        }
    }

    /**
     * Applies a password change bundled with a login attempt, when one was both requested and actually
     * required (a password-reset-token session, or {@code requirePasswordChange="Y"}). Shared by
     * {@link #login}'s own synchronous success path and {@link #completeVerifiedMfaLogin}'s replay of a
     * password-change form submission that first had to go through an MFA challenge, so a forced change
     * is applied the same way regardless of which path got there.
     * @return {@code null} to proceed normally (whether or not a change was applied), or an "error" view
     *         on failure
     */
    private static String applyRequestedPasswordChange(HttpServletRequest request, HttpSession session, LocalDispatcher dispatcher,
            GenericValue userLogin, boolean passwordResetOnly, String username, String password, String token,
            String newPassword, String newPasswordVerify) {
        if (!((passwordResetOnly || (userLogin != null && "Y".equals(userLogin.getString("requirePasswordChange"))))
                && UtilValidate.isNotEmpty(newPassword) && UtilValidate.isNotEmpty(newPasswordVerify))) {
            return null;
        }
        // Passes the already-authenticated userLogin directly rather than login.username/login.password,
        // so ServiceDispatcher.checkAuth() validates it against the account's own stored credentials
        // instead of re-running the full userLogin service -- which, for an MFA-mandated account, is
        // exactly the service-level login pattern the account-lockout fix now denies outright, even
        // though this call only runs once primary authentication (and, when required, MFA) already
        // succeeded. login.token is kept: updatePassword's own business logic uses it separately, to let
        // a password-reset JWT stand in for the current password.
        Map<String, Object> inMap = UtilMisc.<String, Object>toMap(
                "userLogin", userLogin,
                "login.token", token,
                "userLoginId", username,
                "currentPassword", password,
                "newPassword", newPassword,
                "newPasswordVerify", newPasswordVerify);
        Map<String, Object> resultPasswordChange;
        try {
            resultPasswordChange = dispatcher.runSync("updatePassword", inMap);
        } catch (GenericServiceException e) {
            Debug.logError(e, "Error calling updatePassword service", MODULE);
            Map<String, String> messageMap = UtilMisc.toMap("errorMessage", e.getMessage());
            String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.following_error_occurred_during_login",
                    messageMap, UtilHttp.getLocale(request));
            request.setAttribute("_ERROR_MESSAGE_", errMsg);
            return "error";
        }
        if (ServiceUtil.isError(resultPasswordChange)) {
            String errorMessage = (String) resultPasswordChange.get(ModelService.ERROR_MESSAGE);
            if (UtilValidate.isNotEmpty(errorMessage)) {
                Map<String, String> messageMap = UtilMisc.toMap("errorMessage", errorMessage);
                String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.following_error_occurred_during_login",
                        messageMap, UtilHttp.getLocale(request));
                request.setAttribute("_ERROR_MESSAGE_", errMsg);
            }
            request.setAttribute("_ERROR_MESSAGE_LIST_", resultPasswordChange.get(ModelService.ERROR_MESSAGE_LIST));
            return "error";
        }
        try {
            userLogin.refresh();
        } catch (GenericEntityException e) {
            Debug.logError(e, "Error refreshing userLogin value", MODULE);
            Map<String, String> messageMap = UtilMisc.toMap("errorMessage", e.getMessage());
            String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.following_error_occurred_during_login",
                    messageMap, UtilHttp.getLocale(request));
            request.setAttribute("_ERROR_MESSAGE_", errMsg);
            return "error";
        }
        if (passwordResetOnly) {
            // the reset is now complete; let the normal login flow proceed with a full session
            session.removeAttribute(PASSWORD_RESET_ONLY_SESSION_ATTR);
        }
        return null;
    }

    /** Verify the pre-authentication MFA challenge and only then create the normal web session. */
    public static String verifyAuthFactor(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute(MfaServices.PENDING_CHALLENGE) == null) {
            return "error";
        }
        LocalDispatcher dispatcher = (LocalDispatcher) session.getAttribute("dispatcher");
        if (dispatcher == null) {
            dispatcher = (LocalDispatcher) request.getAttribute("dispatcher");
        }
        if (dispatcher == null) {
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_complete_login",
                    UtilHttp.getLocale(request)));
            return "error";
        }
        try {
            Map<String, Object> verification = dispatcher.runSync("verifyUserLoginMfaChallenge",
                    UtilMisc.toMap("request", request, "code", request.getParameter("code")));
            if (Boolean.TRUE.equals(verification.get("accountLocked"))) {
                request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE,
                        "loginevents.mfa_account_disabled_too_many_failed_attempts", UtilHttp.getLocale(request)));
                return "error";
            }
            if (ServiceUtil.isError(verification) || !Boolean.TRUE.equals(verification.get("verified"))) {
                request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_invalid_or_expired_challenge",
                        UtilHttp.getLocale(request)));
                return "authFactorRequired";
            }
            return completeVerifiedMfaLogin(request, response, session, dispatcher);
        } catch (GenericServiceException e) {
            Debug.logError(e, "Unable to verify MFA challenge", MODULE);
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_complete_login",
                    UtilHttp.getLocale(request)));
            return "error";
        }
    }

    /**
     * Finishes a login whose pending MFA challenge is already VERIFIED. Shared by the normal verify-code
     * step above and by {@link #confirmForcedTotpEnrollment}, whose own code check against the
     * newly-activated factor already satisfies the challenge -- it must not submit that same code again
     * here, since consumeTotpCode's replay guard would always reject a repeat of the step it just used.
     */
    private static String completeVerifiedMfaLogin(HttpServletRequest request, HttpServletResponse response,
            HttpSession session, LocalDispatcher dispatcher) throws GenericServiceException {
        Map<String, Object> completion = dispatcher.runSync("completeUserLoginMfa", UtilMisc.toMap("request", request));
        if (ServiceUtil.isError(completion)) {
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_complete_login",
                    UtilHttp.getLocale(request)));
            return "error";
        }
        GenericValue userLogin = (GenericValue) completion.get("userLogin");
        Map<String, Object> userLoginSession = checkMap(completion.get("userLoginSession"), String.class, Object.class);
        Delegator sessionDelegator = (Delegator) session.getAttribute("delegator");
        if (sessionDelegator != null) {
            setWebContextObjects(request, response, sessionDelegator, dispatcher);
        }
        request.changeSessionId();
        session.setAttribute(MfaServices.MFA_VERIFIED_AT, System.currentTimeMillis());
        // Apply any password change bundled with this challenge (the requirePasswordChange form's
        // repost to login()) before doMainLogin, the same order login()'s own synchronous success path
        // uses, so requirePasswordChange already reads "N" by the time it is checked below.
        MfaServices.PendingMfaReplay replay = MfaServices.takePendingMfaReplay(session);
        if (replay != null && "updatePasswordDuringLogin".equals(replay.getKind())) {
            Map<String, String> replayParams = replay.getParams();
            String passwordChangeError = applyRequestedPasswordChange(request, session, dispatcher, userLogin, false,
                    replayParams.get("USERNAME"), replayParams.get("PASSWORD"), replayParams.get("TOKEN"),
                    replayParams.get("newPassword"), replayParams.get("newPasswordVerify"));
            if (passwordChangeError != null) {
                return passwordChangeError;
            }
        }
        if (userLogin != null && "Y".equals(userLogin.getString("requirePasswordChange"))) {
            // As in login(): a forced password change comes before the session is established, so the
            // change form cannot be skipped. The form's repost goes through login() and a new challenge.
            session.removeAttribute(MfaServices.MFA_VERIFIED_AT);
            request.setAttribute("USERNAME", userLogin.getString("userLoginId"));
            return "requirePasswordChange";
        }
        return doMainLogin(request, response, userLogin, userLoginSession);
    }

    /** Begin mandatory TOTP enrollment using only the identity bound to the pre-authentication session. */
    public static String beginForcedTotpEnrollment(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session == null || !Boolean.TRUE.equals(session.getAttribute(MfaServices.PENDING_ENROLLMENT))) {
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_authentication_session_expired_or_invalid",
                    UtilHttp.getLocale(request)));
            return "error";
        }
        String pendingUserId = (String) session.getAttribute(MfaServices.PENDING_USER);
        Delegator delegator = (Delegator) session.getAttribute("delegator");
        LocalDispatcher dispatcher = (LocalDispatcher) session.getAttribute("dispatcher");
        if (dispatcher == null) dispatcher = (LocalDispatcher) request.getAttribute("dispatcher");
        if (pendingUserId == null || delegator == null || dispatcher == null) {
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_begin_enrollment",
                    UtilHttp.getLocale(request)));
            return "error";
        }
        try {
            GenericValue pendingUserLogin = EntityQuery.use(delegator).from("UserLogin")
                    .where("userLoginId", pendingUserId).cache(false).queryOne();
            if (pendingUserLogin == null) return "error";
            Map<String, Object> result = dispatcher.runSync("createUserLoginTotpFactor", UtilMisc.toMap(
                    "userLogin", pendingUserLogin, "label", request.getParameter("label"),
                    "currentPassword", request.getParameter("currentPassword"), "locale", UtilHttp.getLocale(request)));
            if (ServiceUtil.isError(result)) {
                request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_begin_enrollment",
                        UtilHttp.getLocale(request)));
                return "error";
            }
            session.setAttribute(MfaServices.PENDING_ENROLLMENT_FACTOR, result.get("factorId"));
            session.setAttribute("_MFA_PENDING_PROVISIONING_URI_", result.get("provisioningUri"));
            session.setAttribute("_MFA_PENDING_SECRET_", result.get("secret"));
            session.setAttribute("_MFA_PENDING_QR_DATA_URI_", result.get("qrCodeDataUri"));
            request.setAttribute("mfaProvisioningUri", result.get("provisioningUri"));
            request.setAttribute("mfaSecret", result.get("secret"));
            request.setAttribute("mfaQrCodeDataUri", result.get("qrCodeDataUri"));
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("Pragma", "no-cache");
            return "success";
        } catch (GenericEntityException e) {
            Debug.logError(e, "Unable to retrieve the account for forced authenticator enrollment", MODULE);
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_begin_enrollment",
                    UtilHttp.getLocale(request)));
            return "error";
        } catch (GenericServiceException e) {
            Debug.logError(e, "Unable to begin forced authenticator enrollment", MODULE);
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_begin_enrollment",
                    UtilHttp.getLocale(request)));
            return "error";
        }
    }

    /** Validate and activate the factor, then continue the original session-bound login challenge. */
    public static String confirmForcedTotpEnrollment(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        LocalDispatcher dispatcher = session == null ? null : (LocalDispatcher) session.getAttribute("dispatcher");
        if (dispatcher == null) dispatcher = (LocalDispatcher) request.getAttribute("dispatcher");
        if (session == null || dispatcher == null) {
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_session_expired_please_login_again",
                    UtilHttp.getLocale(request)));
            return "error";
        }
        if (session.getAttribute("userLogin") != null) {
            return "success";
        }
        if (!Boolean.TRUE.equals(session.getAttribute(MfaServices.PENDING_ENROLLMENT))) {
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_authentication_session_expired_or_invalid",
                    UtilHttp.getLocale(request)));
            return "error";
        }
        try {
            Map<String, Object> result = dispatcher.runSync("completeForcedTotpEnrollment",
                    UtilMisc.toMap("request", request, "code", request.getParameter("code")));
            if (ServiceUtil.isError(result) || !Boolean.TRUE.equals(result.get("activated"))) {
                request.setAttribute("mfaProvisioningUri", session.getAttribute("_MFA_PENDING_PROVISIONING_URI_"));
                request.setAttribute("mfaSecret", session.getAttribute("_MFA_PENDING_SECRET_"));
                request.setAttribute("mfaQrCodeDataUri", session.getAttribute("_MFA_PENDING_QR_DATA_URI_"));
                response.setHeader("Cache-Control", "no-store");
                response.setHeader("Pragma", "no-cache");
                request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_authenticator_confirmation_failed",
                        UtilHttp.getLocale(request)));
                return "authFactorEnrollmentRequired";
            }
            session.removeAttribute("_MFA_PENDING_PROVISIONING_URI_");
            session.removeAttribute("_MFA_PENDING_SECRET_");
            session.removeAttribute("_MFA_PENDING_QR_DATA_URI_");
            session.removeAttribute(MfaServices.PENDING_ENROLLMENT_FACTOR);
            return completeVerifiedMfaLogin(request, response, session, dispatcher);
        } catch (GenericServiceException e) {
            Debug.logError(e, "Unable to confirm forced authenticator enrollment", MODULE);
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_authenticator_confirmation_failed",
                    UtilHttp.getLocale(request)));
            return "error";
        }
    }

    /**
     * True when the current session completed a required factor within the configured re-auth window.
     * Delegates to {@link MfaServices#hasRecentMfaProof} so there is a single, shared implementation of
     * this step-up gate for every caller (Java controller events and minilang alike).
     */
    public static boolean hasRecentMfaProof(HttpServletRequest request, GenericValue userLogin, LocalDispatcher dispatcher) {
        return MfaServices.hasRecentMfaProof(request, userLogin, dispatcher);
    }

    private static boolean hasRecentMfaProof(HttpServletRequest request, GenericValue userLogin, LocalDispatcher dispatcher,
            boolean acceptBundledCode) {
        return MfaServices.hasRecentMfaProof(request, userLogin, dispatcher, acceptBundledCode);
    }

    /** Revoke one owned factor, or perform a reasoned security-administrator reset action. */
    public static String revokeMfaFactor(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        GenericValue actor = session == null ? null : (GenericValue) session.getAttribute("userLogin");
        LocalDispatcher dispatcher = (LocalDispatcher) request.getAttribute("dispatcher");
        if (actor == null || dispatcher == null) {
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_session_expired_please_login_again",
                    UtilHttp.getLocale(request)));
            return "error";
        }
        String currentPassword = request.getParameter("currentPassword");
        String reason = request.getParameter("reason");
        String factorId = request.getParameter("factorId");
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        // Whether this gate applies depends on who owns the factor, not on whether a reason was supplied:
        // a caller revoking their OWN factor could otherwise skip the recent-proof requirement just by
        // adding a reason, the same way an administrator does for someone else's factor. For admin reset,
        // there is no self re-auth window to check -- the service layer enforces SECURITY_UPDATE plus the
        // mandatory reason instead. For self-service, this gate mirrors beginTotpEnrollment/
        // generateBackupCodes: recent MFA proof (the re-authentication window, or a fresh code submitted
        // alongside this same request) is required unconditionally. A standing password must not bypass
        // it on its own -- the service layer already re-verifies currentPassword for the self-service case
        // regardless, but that alone is not step-up proof, and the whole point of gating this action on
        // recent proof is to require something beyond the password itself.
        boolean revokingOwnFactor = actor.getString("userLoginId").equals(MfaServices.factorOwner(delegator, factorId));
        if (revokingOwnFactor && !hasRecentMfaProof(request, actor, dispatcher)) {
            MfaServices.stashPendingMfaReplay(request, "revokeMfaFactor");
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_reauth_required_before_changing_settings",
                    UtilHttp.getLocale(request)));
            return "authFactorRequired";
        }
        return doRevokeMfaFactor(actor, dispatcher, factorId, currentPassword, reason, UtilHttp.getLocale(request), request);
    }

    private static String doRevokeMfaFactor(GenericValue actor, LocalDispatcher dispatcher, String factorId,
            String currentPassword, String reason, java.util.Locale locale, HttpServletRequest request) {
        try {
            Map<String, Object> result = dispatcher.runSync("revokeUserLoginAuthFactor", UtilMisc.toMap(
                    "userLogin", actor, "factorId", factorId,
                    "currentPassword", currentPassword,
                    "reason", reason, "locale", locale));
            if (ServiceUtil.isError(result)) {
                String errorMsg = ServiceUtil.getErrorMessage(result);
                request.setAttribute("_ERROR_MESSAGE_", UtilValidate.isNotEmpty(errorMsg) ? errorMsg : "Unable to revoke authentication factor");
                return "error";
            }
            request.setAttribute("_EVENT_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_factor_revoked_success",
                    UtilHttp.getLocale(request)));
            return "success";
        } catch (GenericServiceException e) {
            Debug.logError(e, "Unable to revoke authentication factor", MODULE);
            return "error";
        }
    }

    /** Begin self-service TOTP enrollment for the currently authenticated account. */
    public static String beginTotpEnrollment(HttpServletRequest request, HttpServletResponse response) {
        GenericValue userLogin = (GenericValue) request.getSession().getAttribute("userLogin");
        LocalDispatcher dispatcher = (LocalDispatcher) request.getAttribute("dispatcher");
        if (userLogin == null || dispatcher == null) {
            return "error";
        }
        if (!hasRecentMfaProof(request, userLogin, dispatcher)) {
            MfaServices.stashPendingMfaReplay(request, "beginTotpEnrollment");
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_reauth_required_before_changing_settings",
                    UtilHttp.getLocale(request)));
            return "authFactorRequired";
        }
        return doBeginTotpEnrollment(userLogin, dispatcher, request.getParameter("label"), request.getParameter("currentPassword"),
                UtilHttp.getLocale(request), request, response);
    }

    private static String doBeginTotpEnrollment(GenericValue userLogin, LocalDispatcher dispatcher, String label,
            String currentPassword, java.util.Locale locale, HttpServletRequest request, HttpServletResponse response) {
        try {
            Map<String, Object> result = dispatcher.runSync("createUserLoginTotpFactor",
                    UtilMisc.toMap("userLogin", userLogin, "label", label,
                            "currentPassword", currentPassword, "locale", locale));
            if (ServiceUtil.isError(result)) {
                request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_begin_enrollment",
                        UtilHttp.getLocale(request)));
                return "error";
            }
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("Pragma", "no-cache");
            request.setAttribute("mfaFactorId", result.get("factorId"));
            request.setAttribute("mfaProvisioningUri", result.get("provisioningUri"));
            request.setAttribute("mfaSecret", result.get("secret"));
            request.setAttribute("mfaQrCodeDataUri", result.get("qrCodeDataUri"));
            return "success";
        } catch (GenericServiceException e) {
            Debug.logError(e, "Unable to begin authenticator enrollment", MODULE);
            return "error";
        }
    }

    /** Confirm possession of a pending TOTP factor. */
    public static String confirmTotpEnrollment(HttpServletRequest request, HttpServletResponse response) {
        GenericValue userLogin = (GenericValue) request.getSession().getAttribute("userLogin");
        LocalDispatcher dispatcher = (LocalDispatcher) request.getAttribute("dispatcher");
        if (userLogin == null || dispatcher == null) {
            return "error";
        }
        // This request's own "code" confirms the brand-new, not-yet-validated factor -- it is never a
        // step-up code for an existing one, so the bundled-code shortcut must stay off here, or a
        // perfectly valid confirmation code gets misread as a wrong step-up attempt against an existing
        // factor and counted as a failed credential.
        if (!hasRecentMfaProof(request, userLogin, dispatcher, false)) {
            MfaServices.stashPendingMfaReplay(request, "confirmTotpEnrollment");
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_reauth_required_before_changing_settings",
                    UtilHttp.getLocale(request)));
            return "authFactorRequired";
        }
        return doConfirmTotpEnrollment(userLogin, dispatcher, request.getParameter("factorId"), request.getParameter("code"), request);
    }

    private static String doConfirmTotpEnrollment(GenericValue userLogin, LocalDispatcher dispatcher, String factorId,
            String code, HttpServletRequest request) {
        try {
            Map<String, Object> result = dispatcher.runSync("confirmUserLoginTotpFactor", UtilMisc.toMap(
                    "userLogin", userLogin, "factorId", factorId, "code", code));
            if (ServiceUtil.isError(result)) {
                request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_authenticator_confirmation_failed",
                        UtilHttp.getLocale(request)));
                return "error";
            }
            request.getSession().setAttribute(MfaServices.MFA_VERIFIED_AT, System.currentTimeMillis());
            if (result.get("backupCodes") != null) {
                request.setAttribute("mfaBackupCodes", result.get("backupCodes"));
                request.getSession().setAttribute("mfaBackupCodes", result.get("backupCodes"));
            }
            request.setAttribute("_EVENT_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_totp_enrolled_success",
                    UtilHttp.getLocale(request)));
            return "success";
        } catch (GenericServiceException e) {
            Debug.logError(e, "Unable to confirm authenticator enrollment", MODULE);
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_authenticator_confirmation_failed",
                    UtilHttp.getLocale(request)));
            return "error";
        }
    }

    /** Generate a fresh batch of backup recovery codes for the currently authenticated account. */
    public static String generateBackupCodes(HttpServletRequest request, HttpServletResponse response) {
        GenericValue userLogin = (GenericValue) request.getSession().getAttribute("userLogin");
        LocalDispatcher dispatcher = (LocalDispatcher) request.getAttribute("dispatcher");
        if (userLogin == null || dispatcher == null) {
            return "error";
        }
        if (!hasRecentMfaProof(request, userLogin, dispatcher)) {
            MfaServices.stashPendingMfaReplay(request, "generateBackupCodes");
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE,
                    "loginevents.mfa_reauth_required_before_managing_backup_codes", UtilHttp.getLocale(request)));
            return "authFactorRequired";
        }
        return doGenerateBackupCodes(userLogin, dispatcher, request.getParameter("currentPassword"), UtilHttp.getLocale(request), request);
    }

    private static String doGenerateBackupCodes(GenericValue userLogin, LocalDispatcher dispatcher, String currentPassword,
            java.util.Locale locale, HttpServletRequest request) {
        try {
            Map<String, Object> result = dispatcher.runSync("generateUserLoginBackupCodes",
                    UtilMisc.toMap("userLogin", userLogin, "currentPassword", currentPassword, "locale", locale));
            if (ServiceUtil.isError(result)) {
                String errorMsg = ServiceUtil.getErrorMessage(result);
                request.setAttribute("_ERROR_MESSAGE_", UtilValidate.isNotEmpty(errorMsg) ? errorMsg
                        : UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_generate_backup_codes", locale));
                return "error";
            }
            request.setAttribute("mfaBackupCodes", result.get("backupCodes"));
            request.getSession().setAttribute("mfaBackupCodes", result.get("backupCodes"));
            request.setAttribute("_EVENT_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_backup_codes_generated",
                    UtilHttp.getLocale(request)));
            return "success";
        } catch (GenericServiceException e) {
            Debug.logError(e, "Unable to generate backup recovery codes", MODULE);
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_generate_backup_codes",
                    UtilHttp.getLocale(request)));
            return "error";
        }
    }

    /** Re-verify an active session using an MFA factor without requiring full logout. */
    public static String reverifyAuthFactor(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        GenericValue userLogin = session == null ? null : (GenericValue) session.getAttribute("userLogin");
        if (userLogin == null) {
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_user_is_not_logged_in",
                    UtilHttp.getLocale(request)));
            return "error";
        }
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        if (delegator == null && session != null) {
            delegator = (Delegator) session.getAttribute("delegator");
        }
        String code = request.getParameter("code");
        if (UtilValidate.isEmpty(code)) {
            code = request.getParameter("mfaCode");
        }
        if (UtilValidate.isEmpty(code)) {
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE,
                    "loginevents.mfa_authenticator_code_required_to_reverify_session", UtilHttp.getLocale(request)));
            return "authFactorRequired";
        }
        try {
            if (MfaServices.isAccountDisabled(delegator, userLogin.getString("userLoginId"))) {
                // a locked account accepts no further codes, right or wrong, from a session that is still open
                request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE,
                        "loginevents.mfa_account_disabled_too_many_failed_attempts", UtilHttp.getLocale(request)));
                return "error";
            }
            GenericValue usedFactor = MfaServices.consumeFactorCode(delegator, userLogin.getString("userLoginId"), code);
            if (usedFactor == null) {
                MfaServices.recordAuthenticationEvent(delegator, userLogin.getString("userLoginId"),
                        "MFA_REVERIFY_FAILURE", null, null);
                boolean locked = MfaServices.handleFailedMfaReverify(delegator, userLogin.getString("userLoginId"));
                request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, locked
                        ? "loginevents.mfa_account_disabled_too_many_failed_attempts"
                        : "loginevents.mfa_invalid_authenticator_code", UtilHttp.getLocale(request)));
                return "error";
            }
            session.setAttribute(MfaServices.MFA_VERIFIED_AT, System.currentTimeMillis());
            MfaServices.recordAuthenticationEvent(delegator, userLogin.getString("userLoginId"),
                    "MFA_REVERIFY_SUCCESS", usedFactor.getString("factorType"), null);
            MfaServices.clearFailedLoginsOnSuccessfulStepUp(userLogin);
            request.setAttribute("_EVENT_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_factor_verified_success",
                    UtilHttp.getLocale(request)));
            return completePendingMfaReplay(request, response, session, userLogin);
        } catch (GenericEntityException e) {
            Debug.logError(e, "Error verifying authentication factor", MODULE);
            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE, "loginevents.mfa_unable_to_verify_authentication_factor",
                    UtilHttp.getLocale(request)));
            return "error";
        }
    }

    /**
     * Completes the sensitive operation that originally triggered this re-verification (if any), so the
     * user is not asked to resubmit the form they already filled in once MFA is satisfied again. A
     * missing or stale pending replay is not an error: it just means the user reached this screen
     * directly, so the caller falls back to its own plain success message.
     * @param request the current request, reused to run the deferred operation
     * @param response the current response, needed by the TOTP-enrollment replay
     * @param session the current session, already holding the freshly-verified MFA proof
     * @param userLogin the currently authenticated user
     * @return the deferred operation's own result code, or "success" when there was nothing to replay
     */
    private static String completePendingMfaReplay(HttpServletRequest request, HttpServletResponse response,
            HttpSession session, GenericValue userLogin) {
        MfaServices.PendingMfaReplay replay = MfaServices.takePendingMfaReplay(session);
        if (replay == null) {
            return "success";
        }
        LocalDispatcher dispatcher = (LocalDispatcher) request.getAttribute("dispatcher");
        if (dispatcher == null) {
            return "success";
        }
        java.util.Locale locale = UtilHttp.getLocale(request);
        Map<String, String> params = replay.getParams();
        switch (replay.getKind()) {
        case "revokeMfaFactor":
            return doRevokeMfaFactor(userLogin, dispatcher, params.get("factorId"), params.get("currentPassword"),
                    params.get("reason"), locale, request);
        case "beginTotpEnrollment":
            String beginResult = doBeginTotpEnrollment(userLogin, dispatcher, params.get("label"), params.get("currentPassword"),
                    locale, request, response);
            return "success".equals(beginResult) ? "beginTotpEnrollmentReplayed" : beginResult;
        case "confirmTotpEnrollment":
            return doConfirmTotpEnrollment(userLogin, dispatcher, params.get("factorId"), params.get("code"), request);
        case "generateBackupCodes":
            return doGenerateBackupCodes(userLogin, dispatcher, params.get("currentPassword"), locale, request);
        default:
            return "success";
        }
    }


    /**
     * An HTTP WebEvent handler to impersonate a given userLogin without using password. This should run before the security check.
     * @param request The HTTP request object for the current JSP or Servlet request.
     * @param response The HTTP response object for the current JSP or Servlet request.
     * @return Return a boolean which specifies whether or not the calling Servlet or
     *         JSP should generate its own content. This allows an event to override the default content.
     */
    public static String impersonateLogin(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession();
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        String userLoginIdToImpersonate = request.getParameter("userLoginIdToImpersonate");
        GenericValue userLogin = (GenericValue) session.getAttribute("userLogin");
        LocalDispatcher dispatcher;

        if (UtilProperties.getPropertyAsBoolean("security", "security.disable.impersonation", true)) {
            String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.impersonation_disabled", UtilHttp.getLocale(request));
            request.setAttribute("_ERROR_MESSAGE_", errMsg);
            return "error";
        }

        //Check if user has impersonate permission
        Security security = (Security) request.getAttribute("security");
        if (!security.hasEntityPermission("IMPERSONATE", "_ADMIN", userLogin)) {
            String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.unable_to_login_this_application", UtilHttp.getLocale(request));
            request.setAttribute("_ERROR_MESSAGE_", errMsg);
            return "error";
        }

        List<String> errMsgList = new LinkedList<>();
        if (UtilValidate.isNotEmpty(session.getAttribute("originUserLogin"))) {
            errMsgList.add(UtilProperties.getMessage(RESOURCE, "loginevents.origin_username_is_present", UtilHttp.getLocale(request)));
        }
        if (UtilValidate.isEmpty(userLoginIdToImpersonate)) {
            errMsgList.add(UtilProperties.getMessage(RESOURCE, "loginevents.username_was_empty_reenter", UtilHttp.getLocale(request)));
        }

        try {
            GenericValue userLoginToImpersonate = delegator.findOne("UserLogin", false, "userLoginId", userLoginIdToImpersonate);
            if (!hasBasePermission(userLoginToImpersonate, request)) {
                errMsgList.add(UtilProperties.getMessage(RESOURCE, "loginevents.unable_to_login_this_application", UtilHttp.getLocale(request)));
            }
        } catch (GenericEntityException e) {
            String errMsg = "Error impersonating the userLoginId" + userLoginIdToImpersonate;
            Debug.logError(e, errMsg, MODULE);
            errMsgList.add(errMsg);
            request.setAttribute("_ERROR_MESSAGE_LIST_", errMsgList);
            return "error";
        }
        if (!errMsgList.isEmpty()) {
            request.setAttribute("_ERROR_MESSAGE_LIST_", errMsgList);
            return "error";
        }

        ServletContext servletContext = session.getServletContext();

        Debug.logInfo("Setting default delegator", MODULE);
        String delegatorName = delegator.getDelegatorBaseName();
        delegator = DelegatorFactory.getDelegator(delegatorName);
        dispatcher = WebAppUtil.makeWebappDispatcher(servletContext, delegator);

        Map<String, Object> result;
        try {
            // get the visit id to pass to the userLogin for history
            String visitId = VisitHandler.getVisitId(session);
            result = dispatcher.runSync("userImpersonate",
                    UtilMisc.toMap("userLoginIdToImpersonate", userLoginIdToImpersonate,
                            "userLogin", userLogin, "visitId", visitId, "locale", UtilHttp.getLocale(request)));
        } catch (GenericServiceException e) {
            Debug.logError(e, "Error calling userImpersonate service", MODULE);
            Map<String, String> messageMap = UtilMisc.toMap("errorMessage", e.getMessage());
            String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.following_error_occurred_during_login", messageMap,
                    UtilHttp.getLocale(request));
            request.setAttribute("_ERROR_MESSAGE_", errMsg);
            return "error";
        }

        if (ModelService.RESPOND_SUCCESS.equals(result.get(ModelService.RESPONSE_MESSAGE))) {
            userLogin = (GenericValue) result.get("userLogin");
            GenericValue originUserLogin = (GenericValue) result.get("originUserLogin");

            Map<String, Object> userLoginSession = checkMap(result.get("userLoginSession"), String.class, Object.class);

            // check on JavaScriptEnabled
            String javaScriptEnabled = "N".equals(request.getParameter("JavaScriptEnabled"))
                    ? "N" : "Y";
            try {
                dispatcher.runSync("setUserPreference", UtilMisc.toMap("userPrefTypeId", "javaScriptEnabled",
                        "userPrefGroupTypeId", "GLOBAL_PREFERENCES", "userPrefValue", javaScriptEnabled, "userLogin", userLogin));
            } catch (GenericServiceException e) {
                Debug.logError(e, "Error setting user preference", MODULE);
            }

            //add originUserLogin in session
            session.setAttribute("originUserLogin", originUserLogin);
            // finally do the main login routine to set everything else up in the session, etc
            return doMainLogin(request, response, userLogin, userLoginSession);
        } else {
            Map<String, String> messageMap = UtilMisc.toMap("errorMessage", result.get(ModelService.ERROR_MESSAGE));
            String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.following_error_occurred_during_login",
                    messageMap, UtilHttp.getLocale(request));
            request.setAttribute("_ERROR_MESSAGE_", errMsg);
            return "error";
        }
    }

    /**
     * An HTTP WebEvent handler to reverse an impersonate login.
     * @param request The HTTP request object for the current JSP or Servlet request.
     * @param response The HTTP response object for the current JSP or Servlet request.
     * @return Return a boolean which specifies whether or not the calling Servlet or
     *         JSP should generate its own content. This allows an event to override the default content.
     */
    public static String depersonateLogin(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession();
        GenericValue originUserLogin = (GenericValue) session.getAttribute("originUserLogin");
        session.removeAttribute("originUserLogin");

        List<String> errMsgList = new LinkedList<>();
        if (null == originUserLogin) {
            errMsgList.add(UtilProperties.getMessage(RESOURCE, "loginevents.username_was_empty_reenter", UtilHttp.getLocale(request)));
        }
        if (!errMsgList.isEmpty()) {
            request.setAttribute("_ERROR_MESSAGE_LIST_", errMsgList);
            return "error";
        }

        //update the userLogin history, only one impersonation of this user can be active at the same time
        GenericValue userLogin = (GenericValue) session.getAttribute("userLogin");
        EntityCondition conditions = EntityCondition.makeCondition(
                EntityCondition.makeCondition("userLoginId", userLogin.get("userLoginId")),
                EntityCondition.makeCondition("originUserLoginId", originUserLogin.get("userLoginId")),
                EntityUtil.getFilterByDateExpr());
        try {
            //check impersonation process existence to avoid depersonation abuse
            if (EntityQuery.use(originUserLogin.getDelegator()).from("UserLoginHistory").where(conditions).queryCount() == 0) {
                String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.impersonate_NotInProcess", UtilHttp.getLocale(request));
                request.setAttribute("_ERROR_MESSAGE_", errMsg);
                return "error";
            }
            originUserLogin.getDelegator().storeByCondition("UserLoginHistory",
                    UtilMisc.toMap("thruDate", UtilDateTime.nowTimestamp()), conditions);
        } catch (GenericEntityException e) {
            return "error";
        }

        // Log out currentLogin to clean session
        doBasicLogout(userLogin, request, response);

        // Log back the impersonating user
        return doMainLogin(request, response, originUserLogin, null);
    }

    protected static void setWebContextObjects(HttpServletRequest request, HttpServletResponse response, Delegator delegator,
                                               LocalDispatcher dispatcher) {
        HttpSession session = request.getSession();
        // NOTE: we do NOT want to set this in the servletContext, only in the request and session
        // We also need to setup the security objects since they are dependent on the delegator
        Security security = null;
        try {
            security = SecurityFactory.getInstance(delegator);
        } catch (SecurityConfigurationException e) {
            Debug.logError(e, MODULE);
        }
        request.setAttribute("delegator", delegator);
        request.setAttribute("dispatcher", dispatcher);
        request.setAttribute("security", security);

        session.setAttribute("delegatorName", delegator.getDelegatorName());
        session.setAttribute("delegator", delegator);
        session.setAttribute("dispatcher", dispatcher);
        session.setAttribute("security", security);

        // get rid of the visit info since it was pointing to the previous database, and get a new one
        session.removeAttribute("visitor");
        session.removeAttribute("visit");
        VisitHandler.getVisitor(request, response);
        VisitHandler.getVisit(session);
    }

    public static String doMainLogin(HttpServletRequest request, HttpServletResponse response, GenericValue userLogin,
                                     Map<String, Object> userLoginSession) {
        HttpSession session = request.getSession();
        boolean authoriseLoginDuringImpersonate = EntityUtilProperties.propertyValueEquals("security",
                "security.login.authorised.during.impersonate", "true");
        if (!authoriseLoginDuringImpersonate && checkImpersonationInProcess(request, response) != null) {
            return "error";
        }
        if (userLogin != null && hasBasePermission(userLogin, request)) {
            doBasicLogin(userLogin, request, response);
        } else {
            String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.unable_to_login_this_application", UtilHttp.getLocale(request));
            request.setAttribute("_ERROR_MESSAGE_", errMsg);
            return "error";
        }

        if (userLoginSession != null) {
            session.setAttribute("userLoginSession", userLoginSession);
        }

        request.setAttribute("_LOGIN_PASSED_", "TRUE");

        if (!"Y".equals(UtilProperties.getPropertyValue(SEC_PROPERTIES, "security.login.loginEventsAfterBasicLogin", "N"))) {
            // run the after-login events
            RequestHandler rh = RequestHandler.getRequestHandler(request.getSession().getServletContext());
            rh.runAfterLoginEvents(request, response);
        }
        // Create a secured cookie with the correct userLoginId
        createSecuredLoginIdCookie(request, response);

        // Create a secured cookie with a jwt contains the userLoginId
        createSecuredLoginJwtCookie(request, response);

        // make sure the autoUserLogin is set to the same and that the client cookie has the correct userLoginId
        autoLoginSet(request, response);

        return autoLoginCheck(request, response);
    }

    public static void doBasicLogin(GenericValue userLogin, HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession();
        session.setAttribute("userLogin", userLogin);

        String javaScriptEnabled = null;
        try {
            LocalDispatcher dispatcher = (LocalDispatcher) request.getAttribute("dispatcher");
            Map<String, Object> result = dispatcher.runSync("getUserPreference", UtilMisc.toMap("userPrefTypeId",
                    "javaScriptEnabled", "userPrefGroupTypeId", "GLOBAL_PREFERENCES", "userLogin", userLogin));
            javaScriptEnabled = (String) result.get("userPrefValue");
        } catch (GenericServiceException e) {
            Debug.logError(e, "Error getting user preference", MODULE);
        }
        session.setAttribute("javaScriptEnabled", !"N".equals(javaScriptEnabled));

        //init theme from user preference, clean the current visualTheme value in session and restart the resolution
        UtilHttp.setVisualTheme(session, null);
        UtilHttp.setVisualTheme(session, ThemeFactory.resolveVisualTheme(request));

        ModelEntity modelUserLogin = userLogin.getModelEntity();
        if (modelUserLogin.isField("partyId")) {
            // if partyId is a field, then we should have these relations defined
            try {
                GenericValue person = userLogin.getRelatedOne("Person", false);
                GenericValue partyGroup = userLogin.getRelatedOne("PartyGroup", false);
                if (person != null) session.setAttribute("person", person);
                if (partyGroup != null) session.setAttribute("partyGroup", partyGroup);
            } catch (GenericEntityException e) {
                Debug.logError(e, "Error getting person/partyGroup info for session, ignoring...", MODULE);
            }
        }

        // let the visit know who the user is
        VisitHandler.setUserLogin(session, userLogin, false);
    }

    /**
     * An HTTP WebEvent handler that logs out a userLogin by clearing the session.
     * @param request The HTTP request object for the current request.
     * @param response The HTTP response object for the current request.
     * @return Return a boolean which specifies whether or not the calling request
     *        should generate its own content. This allows an event to override the default content.
     */
    public static String logout(HttpServletRequest request, HttpServletResponse response) {
        // run the before-logout events
        RequestHandler rh = RequestHandler.getRequestHandler(request.getSession().getServletContext());
        rh.runBeforeLogoutEvents(request, response);

        // invalidate the security group list cache
        GenericValue userLogin = (GenericValue) request.getSession().getAttribute("userLogin");

        doBasicLogout(userLogin, request, response);
        if (request.getAttribute("_AUTO_LOGIN_LOGOUT_") == null) {
            return autoLoginCheck(request, response);
        }
        return "success";
    }

    public static void doBasicLogout(GenericValue userLogin, HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession();

        Delegator delegator = (Delegator) request.getAttribute("delegator");
        Security security = (Security) request.getAttribute("security");

        if (security != null && userLogin != null) {
            security.clearUserData(userLogin);
        }

        // set the logged out flag
        if (userLogin != null) {
            LoginWorker.setLoggedOut(userLogin.getString("userLoginId"), delegator);
        }

        // this is a setting we don't want to lose, although it would be good to have a more general solution here...
        String currCatalog = (String) session.getAttribute("CURRENT_CATALOG_ID");
        // also make sure the delegatorName is preserved, especially so that a new Visit can be created
        String delegatorName = (String) session.getAttribute("delegatorName");
        // also save the shopping cart if we have one
        // DON'T save the cart, causes too many problems: security issues with things done in cart to easy to miss,
        // especially bad on public systems; was put in here because of the "not me" link for auto-login stuff,
        // but that is a small problem compared to what it causes
        //ShoppingCart shoppingCart = (ShoppingCart) session.getAttribute("shoppingCart");

        // clean up some request attributes to which may no longer be valid now that user has logged out
        request.removeAttribute("delegator");
        request.removeAttribute("dispatcher");
        request.removeAttribute("security");

        // now empty out the session
        session.invalidate();
        session = request.getSession(true);

        if (EntityUtilProperties.propertyValueEquals("security", "security.login.tomcat.sso", "true")) {
            try {
                // log out from Tomcat SSO
                request.logout();
            } catch (ServletException e) {
                Debug.logError(e, MODULE);
            }
        }
        if ("Y".equals(UtilProperties.getPropertyValue(SEC_PROPERTIES, "security.login.loginEventsAfterBasicLogin", "N"))) {
            // run the after-login events
            RequestHandler rh = RequestHandler.getRequestHandler(request.getSession().getServletContext());
            rh.runAfterLoginEvents(request, response);
        }

        // setup some things that should always be there
        UtilHttp.setInitialRequestInfo(request);

        if (currCatalog != null) session.setAttribute("CURRENT_CATALOG_ID", currCatalog);
        if (delegatorName != null) {
            //Commented it as multi tenancy support is now available for front-store application as well.
            // if there is a tenantId in the delegatorName remove it now so that tenant selection doesn't last beyond logout
            /*if (delegatorName.indexOf('#') > 0) {
                delegatorName = delegatorName.substring(0, delegatorName.indexOf('#'));
            }*/
            session.setAttribute("delegatorName", delegatorName);

            delegator = DelegatorFactory.getDelegator(delegatorName);
            LocalDispatcher dispatcher = WebAppUtil.makeWebappDispatcher(session.getServletContext(), delegator);
            setWebContextObjects(request, response, delegator, dispatcher);
        }

        // DON'T save the cart, causes too many problems: if (shoppingCart != null) session.setAttribute("shoppingCart",
        // new WebShoppingCart(shoppingCart, session));
    }

    // Set an autologin cookie for the webapp if it requests it
    public static String autoLoginSet(HttpServletRequest request, HttpServletResponse response) {
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        HttpSession session = request.getSession();
        GenericValue userLogin = (GenericValue) session.getAttribute("userLogin");
        String serverId = (String) request.getServletContext().getAttribute("_serverId");
        String applicationName = UtilHttp.getApplicationName(request);
        Optional<WebappInfo> webappInfo = WEBAPPS.getWebappInfo(serverId, applicationName);
        if (userLogin != null
                // When using an empty mountpoint, ie using root as mountpoint. Beware: works only for 1 webapp!
                && webappInfo.map(WebappInfo::isAutologinCookieUsed).orElse(!webappInfo.isPresent())) {
            Cookie autoLoginCookie = new Cookie(getAutoLoginCookieName(request), userLogin.getString("userLoginId"));
            autoLoginCookie.setMaxAge(60 * 60 * 24 * 365);
            autoLoginCookie.setDomain(EntityUtilProperties.getPropertyValue("url", "cookie.domain", delegator));
            autoLoginCookie.setPath("root".equals(applicationName) ? "/" : request.getContextPath());
            autoLoginCookie.setSecure(true);
            autoLoginCookie.setHttpOnly(true);
            response.addCookie(autoLoginCookie);

            return autoLoginCheck(delegator, session, userLogin.getString("userLoginId"));
        } else {
            return "success";
        }
    }

    // Create a securedLoginId cookie for the browser session
    public static void createSecuredLoginIdCookie(HttpServletRequest request, HttpServletResponse response) {
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        HttpSession session = request.getSession();
        GenericValue userLogin = (GenericValue) session.getAttribute("userLogin");
        String applicationName = UtilHttp.getApplicationName(request);
        if (userLogin != null) {
            Cookie securedLoginIdCookie = new Cookie(getSecuredLoginIdCookieName(request), userLogin.getString("userLoginId"));
            securedLoginIdCookie.setMaxAge(-1);
            securedLoginIdCookie.setDomain(EntityUtilProperties.getPropertyValue("url", "cookie.domain", delegator));
            securedLoginIdCookie.setPath("root".equals(applicationName) ? "/" : request.getContextPath());
            securedLoginIdCookie.setSecure(true);
            securedLoginIdCookie.setHttpOnly(true);
            response.addCookie(securedLoginIdCookie);
        }
    }

    /**
     * Set to response a cookie that contains an identification jwt to share with some other webapp who authenticate with
     * event securedUserLoginByJWTCookie
     * @param request
     * @param response
     */
    public static void createSecuredLoginJwtCookie(HttpServletRequest request, HttpServletResponse response) {
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        HttpSession session = request.getSession();
        GenericValue userLogin = (GenericValue) session.getAttribute("userLogin");
        if (userLogin != null) {
            try {
                String cookieName = "securedLoginToken";
                Cookie securedLoginTokenCookie = new Cookie(cookieName,
                        SecurityUtil.generateJwtToAuthenticateUserLogin(
                                delegator, userLogin.getString("userLoginId")));
                String cookieDomain = "";
                try {
                    WebSiteProperties webSiteProperties = WebSiteProperties.from(request);
                    cookieDomain = webSiteProperties != null
                            ? webSiteProperties.getHttpsHost()
                            : EntityUtilProperties.getPropertyValue("url", "cookie.domain", delegator);
                } catch (GenericEntityException ignored) { }
                securedLoginTokenCookie.setDomain(cookieDomain);
                securedLoginTokenCookie.setPath("/");
                securedLoginTokenCookie.setSecure(true);
                securedLoginTokenCookie.setHttpOnly(true);
                response.addCookie(securedLoginTokenCookie);
            } catch (Exception ignored) { }
        }
    }

    protected static String getAutoLoginCookieName(HttpServletRequest request) {
        return UtilHttp.getApplicationName(request) + ".autoUserLoginId";
    }

    protected static String getSecuredLoginIdCookieName(HttpServletRequest request) {
        return UtilHttp.getApplicationName(request) + ".securedLoginId";
    }
    public static String getAutoUserLoginId(HttpServletRequest request) {
        String autoUserLoginId = null;
        Cookie[] cookies = request.getCookies();
        if (Debug.verboseOn()) {
            Debug.logVerbose("Cookies: " + Arrays.toString(cookies), MODULE);
        }
        if (cookies != null) {
            for (Cookie cookie: cookies) {
                if (cookie.getName().equals(getAutoLoginCookieName(request))) {
                    autoUserLoginId = cookie.getValue();
                    break;
                }
            }
        }
        return autoUserLoginId;
    }
    public static String getSecuredUserLoginId(HttpServletRequest request) {
        String securedUserLoginId = null;
        Cookie[] cookies = request.getCookies();
        if (Debug.verboseOn()) {
            Debug.logVerbose("Cookies: " + Arrays.toString(cookies), MODULE);
        }
        if (cookies != null) {
            for (Cookie cookie: cookies) {
                String cookieName = getSecuredLoginIdCookieName(request);
                if (cookie.getName().equals(cookieName)) {
                    securedUserLoginId = cookie.getValue();
                    break;
                }
            }
        }

        // Verify the plain-text cookie against the mathematically secure JWT token
        if (UtilValidate.isNotEmpty(securedUserLoginId)) {
            String jwtUserLoginId = getSecuredUserLoginByJWT(request);
            if (UtilValidate.isEmpty(jwtUserLoginId) || !securedUserLoginId.equals(jwtUserLoginId)) {
                Debug.logWarning("Cookie securedLoginId [" + securedUserLoginId
                        + "] does not match or is missing a valid securedLoginToken JWT.", MODULE);
                return null;
            }
        }

        return securedUserLoginId;
    }
    public static String getSecuredUserLoginByJWT(HttpServletRequest request) {
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            Optional<Cookie> securedCookie = Arrays.stream(cookies)
                    .filter(cookie -> cookie.getName().equals("securedLoginToken"))
                    .findFirst();
            if (securedCookie.isPresent()) {
                try {
                    DecodedJWT jwt = JWT.decode(securedCookie.get().getValue());
                    if (SecurityUtil.authenticateUserLoginByJWT(delegator,
                            jwt.getClaim("userLoginId").asString(), jwt.getToken())) {
                        return jwt.getClaim("userLoginId").asString();
                    }
                } catch (Exception failed) {
                    Debug.logWarning(failed, MODULE);
                }
            }
        }
        return null;
    }

    public static String autoLoginCheck(HttpServletRequest request, HttpServletResponse response) {
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        HttpSession session = request.getSession();
        GenericValue autoUserLogin = (GenericValue) session.getAttribute("autoUserLogin");
        if (autoUserLogin != null) {
            return "success";
        }
        return autoLoginCheck(delegator, session, getAutoUserLoginId(request));
    }

    public static String securedUserLoginByJWTCookie(HttpServletRequest request, HttpServletResponse response) {
        String userLoginId = getSecuredUserLoginByJWT(request);
        if (userLoginId != null) {
            return loginUserWithUserLoginId(request, response, userLoginId);
        }
        return "success";
    }

    private static String autoLoginCheck(Delegator delegator, HttpSession session, String autoUserLoginId) {
        if (autoUserLoginId != null) {
            if (Debug.infoOn()) {
                Debug.logInfo("Running autoLogin check.", MODULE);
            }
            try {
                GenericValue autoUserLogin = EntityQuery.use(delegator).from("UserLogin").where("userLoginId", autoUserLoginId).queryOne();
                if (autoUserLogin != null) {
                    session.setAttribute("autoUserLogin", autoUserLogin);
                    session.setAttribute("autoName", autoUserLogin.getString("userFullName"));
                }
            } catch (GenericEntityException e) {
                Debug.logError(e, "Cannot get autoUserLogin information: " + e.getMessage(), MODULE);
            }
        }
        return "success";
    }

    public static String autoLoginRemove(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession();
        GenericValue userLogin = (GenericValue) session.getAttribute("autoUserLogin");

        // remove the cookie
        if (userLogin != null) {
            Delegator delegator = (Delegator) request.getAttribute("delegator");
            String applicationName = UtilHttp.getApplicationName(request);
            Cookie autoLoginCookie = new Cookie(getAutoLoginCookieName(request), userLogin.getString("userLoginId"));
            autoLoginCookie.setMaxAge(0);
            autoLoginCookie.setDomain(EntityUtilProperties.getPropertyValue("url", "cookie.domain", delegator));
            autoLoginCookie.setPath("root".equals(applicationName) ? "/" : request.getContextPath());
            autoLoginCookie.setSecure(true);
            response.addCookie(autoLoginCookie);
        }
        // remove the session attributes
        session.removeAttribute("autoUserLogin");
        session.removeAttribute("autoName");
        // logout the user if logged in.
        if (session.getAttribute("userLogin") != null) {
            request.setAttribute("_AUTO_LOGIN_LOGOUT_", Boolean.TRUE);
            return logout(request, response);
        }
        return "success";
    }
    public static boolean isUserLoggedIn(HttpServletRequest request) {
        HttpSession session = request.getSession();
        GenericValue currentUserLogin = (GenericValue) session.getAttribute("userLogin");
        if (currentUserLogin != null) {
            String hasLoggedOut = currentUserLogin.getString("hasLoggedOut");
            if (hasLoggedOut != null && "N".equals(hasLoggedOut)) {
                return true;
            }
            // User is not logged in so lets clear the attribute
            session.setAttribute("userLogin", null);
        }
        return false;
    }

    /**
     * Checks whether an MFA challenge or forced enrollment is currently pending for this session.
     * Preprocessors (header login, cert login, remote user, JWT) must not re-trigger primary authentication
     * while the user is actively completing their second factor challenge.
     */
    public static boolean isMfaInProgress(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null && (session.getAttribute(MfaServices.PENDING_CHALLENGE) != null
                || session.getAttribute(MfaServices.PENDING_ENROLLMENT) != null
                || session.getAttribute(MfaServices.PENDING_USER) != null)) {
            return true;
        }
        return false;
    }

    /**
     * This method will log in a user with only their username (userLoginId).
     * @param request
     * @param response
     * @param userLoginId
     * @return Returns "success" if user could be logged in or "error" if there was a problem.
     */
    public static String loginUserWithUserLoginId(HttpServletRequest request, HttpServletResponse response, String userLoginId) {
        return loginUserWithUserLoginId(request, response, userLoginId, AuthenticationContext.METHOD_PASSWORD);
    }

    public static String loginUserWithUserLoginId(HttpServletRequest request, HttpServletResponse response,
            String userLoginId, String authMethod) {
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        try {
            GenericValue userLogin = EntityQuery.use(delegator).from("UserLogin").where("userLoginId", userLoginId).queryOne();
            if (userLogin != null) {
                String enabled = userLogin.getString("enabled");
                if (enabled == null || "Y".equals(enabled)) {
                    boolean mfaEnabled = Boolean.parseBoolean(EntityUtilProperties.getPropertyValue("security",
                            "security.login.authFactor.enable", "false", delegator))
                            || MfaServices.hasActiveFactor(delegator, userLoginId);
                    if (mfaEnabled) {
                        LocalDispatcher dispatcher = (LocalDispatcher) request.getAttribute("dispatcher");
                        if (dispatcher == null) {
                            ServletContext servletContext = request.getSession().getServletContext();
                            dispatcher = WebAppUtil.makeWebappDispatcher(servletContext, delegator);
                        }
                        AuthenticationContext authCtx = new AuthenticationContext(authMethod);
                        Map<String, Object> policyResult = dispatcher.runSync("isUserLoginMfaRequired",
                                UtilMisc.toMap("userLoginId", userLogin.getString("userLoginId"), "authenticationContext", authCtx));
                        if (ServiceUtil.isError(policyResult)) {
                            return "error";
                        }
                        if (Boolean.TRUE.equals(policyResult.get("required"))) {
                            HttpSession session = request.getSession();
                            session.removeAttribute("userLogin");
                            session.setAttribute(MfaServices.PENDING_USER, userLogin.getString("userLoginId"));
                            Map<String, Object> challengeResult = dispatcher.runSync("createUserLoginMfaChallenge",
                                    UtilMisc.toMap("userLogin", userLogin, "request", request));
                            request.setAttribute("_ERROR_MESSAGE_", UtilProperties.getMessage(RESOURCE,
                                    "loginevents.mfa_authentication_factor_required_to_complete_sign_in", UtilHttp.getLocale(request)));
                            if (Boolean.TRUE.equals(challengeResult.get("mustEnroll"))) {
                                return "authFactorEnrollmentRequired";
                            }
                            return "authFactorRequired";
                        }
                        if (Boolean.TRUE.equals(policyResult.get("mfaSatisfied"))) {
                            request.getSession().setAttribute(MfaServices.MFA_VERIFIED_AT, System.currentTimeMillis());
                            MfaServices.recordAuthenticationEvent(delegator, userLogin.getString("userLoginId"),
                                    "MFA_EXTERNAL_ASSURANCE", authMethod, null);
                        }
                    }

                    userLogin.set("hasLoggedOut", "N");
                    userLogin.store();

                    // login the user
                    Map<String, Object> ulSessionMap = LoginWorker.getUserLoginSession(userLogin);
                    return doMainLogin(request, response, userLogin, ulSessionMap); // doing the main login
                }
            }
        } catch (GeneralException e) {
            Debug.logError(e, MODULE);
        }
        // Shouldn't be here if all went well
        return "error";
    }

    // preprocessor method to login a user from a HTTP request header (configured in security.properties)
    public static String checkRequestHeaderLogin(HttpServletRequest request, HttpServletResponse response) {
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        String httpHeader = EntityUtilProperties.getPropertyValue("security", "security.login.http.header", null, delegator);

        // make sure the header field is set in security.properties; if not, then this is disabled and just return
        if (UtilValidate.isNotEmpty(httpHeader)) {
            if (isMfaInProgress(request)) {
                return "success";
            }

            // make sure the user isn't already logged in
            if (!LoginWorker.isUserLoggedIn(request)) {
                // user is not logged in; check the header field
                String headerValue = request.getHeader(httpHeader);
                if (UtilValidate.isNotEmpty(headerValue)) {
                    return LoginWorker.loginUserWithUserLoginId(request, response, headerValue, AuthenticationContext.METHOD_HTTP_HEADER);
                } else {
                    // empty headerValue is not good
                    return "error";
                }
            }
        }

        return "success";
    }

    // preprocessor method to login a user from HttpServletRequest.getRemoteUser() (configured in security.properties)
    public static String checkServletRequestRemoteUserLogin(HttpServletRequest request, HttpServletResponse response) {
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        Boolean allowRemoteUserLogin = "true".equals(EntityUtilProperties.getPropertyValue("security",
                "security.login.http.servlet.remoteuserlogin.allow", "false", delegator));
        // make sure logging users via remote user is allowed in security.properties; if not just return
        if (allowRemoteUserLogin) {
            if (isMfaInProgress(request)) {
                return "success";
            }

            // make sure the user isn't already logged in
            if (!LoginWorker.isUserLoggedIn(request)) {
                // lets grab the remoteUserId
                String remoteUserId = request.getRemoteUser();
                if (UtilValidate.isNotEmpty(remoteUserId)) {
                    return LoginWorker.loginUserWithUserLoginId(request, response, remoteUserId, AuthenticationContext.METHOD_REMOTE_USER);
                } else {
                    // empty remoteUserId is not good
                    return "error";
                }
            }
        }
        Boolean useTomcatSSO = EntityUtilProperties.propertyValueEquals("security", "security.login.tomcat.sso", "true");
        if (useTomcatSSO) {
            if (isMfaInProgress(request)) {
                return "success";
            }

            // make sure the user isn't already logged in
            if (!LoginWorker.isUserLoggedIn(request)) {
                String remoteUserId = request.getRemoteUser();
                if (UtilValidate.isNotEmpty(remoteUserId)) {
                    return LoginWorker.loginUserWithUserLoginId(request, response, remoteUserId, AuthenticationContext.METHOD_TOMCAT_SSO);
                } else {
                    // user is/has logged out at this point
                    return "success";
                }
            }
        }

        return "success";
    }
    // preprocessor method to login a user w/ client certificate see security.properties to configure the pattern of CN
    public static String check509CertLogin(HttpServletRequest request, HttpServletResponse response) {
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        boolean doCheck = "true".equalsIgnoreCase(EntityUtilProperties.getPropertyValue("security", "security.login.cert.allow", "true", delegator));
        if (doCheck) {
            if (isMfaInProgress(request)) {
                return "success";
            }
            HttpSession session = request.getSession();
            GenericValue currentUserLogin = (GenericValue) session.getAttribute("userLogin");
            if (currentUserLogin != null) {
                String hasLoggedOut = currentUserLogin.getString("hasLoggedOut");
                if (hasLoggedOut != null && "Y".equals(hasLoggedOut)) {
                    currentUserLogin = null;
                }
            }

            String cnPattern = EntityUtilProperties.getPropertyValue("security", "security.login.cert.pattern", "(.*)", delegator);
            Pattern pattern = Pattern.compile(cnPattern);
            //Debug.logInfo("CN Pattern: " + cnPattern, MODULE);

            if (currentUserLogin == null) {
                X509Certificate[] clientCerts = (X509Certificate[]) request.getAttribute("jakarta.servlet.request.X509Certificate"); // 2.2 spec
                if (clientCerts == null) {
                    clientCerts = (X509Certificate[]) request.getAttribute("javax.net.ssl.peer_certificates"); // 2.1 spec
                }

                if (clientCerts != null) {
                    String userLoginId = null;

                    for (int i = 0; i < clientCerts.length; i++) {
                        //X500Principal x500 = clientCerts[i].getSubjectX500Principal();
                        //Debug.logInfo("Checking client certification for authentication: " + x500.getName(), MODULE);

                        Map<String, String> x500Map = KeyStoreUtil.getCertX500Map(clientCerts[i]);
                        if (i == 0) {
                            String cn = x500Map.get("CN");
                            cn = cn.replace("\\", "");
                            Matcher m = pattern.matcher(cn);
                            if (m.matches()) {
                                userLoginId = m.group(1);
                            } else {
                                if (Debug.infoOn()) {
                                    Debug.logInfo("Client certificate CN does not match pattern: [" + cnPattern + "]", MODULE);
                                }
                            }
                        }

                        try {
                            // check for a valid issuer (or generated cert data)
                            if (LoginWorker.checkValidIssuer(delegator, x500Map, clientCerts[i].getSerialNumber())) {
                                //Debug.logInfo("Looking up userLogin from CN: " + userLoginId, MODULE);

                                String result = LoginWorker.loginUserWithUserLoginId(request, response, userLoginId,
                                        AuthenticationContext.METHOD_X509);
                                if (!"error".equals(result)) {
                                    // Success, or a genuine MFA step-up signal: return it. "error" here just
                                    // means this certificate's userLoginId was not found or not enabled, which
                                    // was never this preprocessor's own failure -- before this lookup was
                                    // folded into the shared loginUserWithUserLoginId helper, an unmatched
                                    // certificate fell through to try the next one in the chain instead of
                                    // failing the whole request; continue the loop the same way here too.
                                    return result;
                                }
                            }
                        } catch (GeneralException e) {
                            Debug.logError(e, MODULE);
                        }
                    }
                }
            }
        }

        return "success";
    }

    protected static boolean checkValidIssuer(Delegator delegator, Map<String, String> x500Map, BigInteger serialNumber) throws GeneralException {
        List<EntityCondition> conds = new LinkedList<>();
        conds.add(EntityCondition.makeCondition(EntityOperator.OR, EntityCondition.makeConditionMap("commonName", x500Map.get("CN")),
                EntityCondition.makeConditionMap("commonName", null),
                EntityCondition.makeConditionMap("commonName", "")));

        conds.add(EntityCondition.makeCondition(EntityOperator.OR, EntityCondition.makeConditionMap("organizationalUnit", x500Map.get("OU")),
                EntityCondition.makeConditionMap("organizationalUnit", null),
                EntityCondition.makeConditionMap("organizationalUnit", "")));

        conds.add(EntityCondition.makeCondition(EntityOperator.OR, EntityCondition.makeConditionMap("organizationName", x500Map.get("O")),
                EntityCondition.makeConditionMap("organizationName", null),
                EntityCondition.makeConditionMap("organizationName", "")));

        conds.add(EntityCondition.makeCondition(EntityOperator.OR, EntityCondition.makeConditionMap("cityLocality", x500Map.get("L")),
                EntityCondition.makeConditionMap("cityLocality", null),
                EntityCondition.makeConditionMap("cityLocality", "")));

        conds.add(EntityCondition.makeCondition(EntityOperator.OR, EntityCondition.makeConditionMap("stateProvince", x500Map.get("ST")),
                EntityCondition.makeConditionMap("stateProvince", null),
                EntityCondition.makeConditionMap("stateProvince", "")));

        conds.add(EntityCondition.makeCondition(EntityOperator.OR, EntityCondition.makeConditionMap("country", x500Map.get("C")),
                EntityCondition.makeConditionMap("country", null),
                EntityCondition.makeConditionMap("country", "")));

        conds.add(EntityCondition.makeCondition(EntityOperator.OR, EntityCondition.makeConditionMap("serialNumber", serialNumber.toString(16)),
                EntityCondition.makeConditionMap("serialNumber", null),
                EntityCondition.makeConditionMap("serialNumber", "")));

        EntityConditionList<EntityCondition> condition = EntityCondition.makeCondition(conds);
        if (Debug.infoOn()) {
            Debug.logInfo("Doing issuer lookup: " + condition.toString(), MODULE);
        }
        long count = EntityQuery.use(delegator).from("X509IssuerProvision").where(condition).queryCount();
        return count > 0;
    }

    public static boolean isFlaggedLoggedOut(GenericValue userLogin, Delegator delegator) {
        if ("true".equalsIgnoreCase(EntityUtilProperties.getPropertyValue("security", "login.disable.global.logout", delegator))) {
            return false;
        }
        if (userLogin == null || userLogin.get("userLoginId") == null) {
            return true;
        }
        // refresh the login object -- maybe cache this?
        try {
            userLogin.refreshFromCache();
        } catch (GenericEntityException e) {
            if (Debug.warningOn()) {
                Debug.logWarning(e, "Unable to refresh UserLogin", MODULE);
            }
        }
        return (userLogin.get("hasLoggedOut") != null
                ? "Y".equalsIgnoreCase(userLogin.getString("hasLoggedOut")) : false);
    }

    /**
     * Returns <code>true</code> if the specified user is authorized to access the specified web application.
     * @param info
     * @param security
     * @param userLogin
     * @return <code>true</code> if the specified user is authorized to access the specified web application
     */
    public static boolean hasApplicationPermission(ComponentConfig.WebappInfo info, Security security, GenericValue userLogin) {
        // New authorization attribute takes precedence.
        String accessPermission = info.getAccessPermission();
        if (!accessPermission.isEmpty()) {
            return security.hasPermission(accessPermission, userLogin);
        }
        for (String permission: info.getBasePermission()) {
            if (!"NONE".equals(permission) && !security.hasEntityPermission(permission, "_VIEW", userLogin)) {
                return false;
            }
        }
        return true;
    }

    public static boolean hasBasePermission(GenericValue userLogin, HttpServletRequest request) {
        ServletContext context = request.getServletContext();
        Security security = (Security) request.getAttribute("security");
        if (security == null) {
            // ContextFilter may not have run yet for this request (e.g. when ControlFilter is mapped
            // before ContextFilter); the same Security instance is already cached on the ServletContext.
            security = (Security) context.getAttribute("security");
        }
        if (security != null) {
            String serverId = (String) context.getAttribute("_serverId");
            // get a context path from the request, if it is empty then assume it is the root mount point
            String contextPath = request.getContextPath();
            if (UtilValidate.isEmpty(contextPath)) {
                contextPath = "/";
            }
            ComponentConfig.WebappInfo info = ComponentConfig.getWebAppInfo(serverId, contextPath);
            if (info != null) {
                return hasApplicationPermission(info, security, userLogin);
            } else {
                if (Debug.infoOn()) {
                    Debug.logInfo("No webapp configuration found for : " + serverId + " / " + contextPath, MODULE);
                }
            }
        } else {
            if (Debug.warningOn() && !GenericValue.getStackTraceAsString().contains("ControlFilter")) {
                Debug.logWarning("Received a null Security object from HttpServletRequest", MODULE);
            }
        }
        return true;
    }

    /**
     * Returns a <code>Collection</code> of <code>WebappInfo</code> instances that the specified
     * user is authorized to access.
     * @param security
     * @param userLogin
     * @param serverName
     * @param menuName
     * @return A <code>Collection</code> <code>WebappInfo</code> instances that the specified
     * user is authorized to access
     */
    public static Collection<ComponentConfig.WebappInfo> getAppBarWebInfos(Security security, GenericValue userLogin, String serverName,
                                                                           String menuName) {
        Collection<ComponentConfig.WebappInfo> allInfos = WEBAPPS.getAppBarWebInfos(serverName, menuName);
        Collection<ComponentConfig.WebappInfo> allowedInfos = new ArrayList<>(allInfos.size());
        for (ComponentConfig.WebappInfo info : allInfos) {
            if (hasApplicationPermission(info, security, userLogin)) {
                allowedInfos.add(info);
            }
        }
        return allowedInfos;
    }

    public static Map<String, Object> getUserLoginSession(GenericValue userLogin) {
        Delegator delegator = userLogin.getDelegator();
        GenericValue userLoginSession;
        Map<String, Object> userLoginSessionMap = null;
        try {
            userLoginSession = userLogin.getRelatedOne("UserLoginSession", false);
            if (userLoginSession != null) {
                Object deserObj = XmlSerializer.deserialize(userLoginSession.getString("sessionData"), delegator);
                //don't check, just cast, if it fails it will get caught and reported below; if (deserObj instanceof Map)
                userLoginSessionMap = checkMap(deserObj, String.class, Object.class);
            }
        } catch (GenericEntityException ge) {
            if (Debug.warningOn()) {
                Debug.logWarning(ge, "Cannot get UserLoginSession for UserLogin ID: " + userLogin.getString("userLoginId"), MODULE);
            }
        } catch (Exception e) {
            if (Debug.warningOn()) {
                Debug.logWarning(e, "Problems deserializing UserLoginSession", MODULE);
            }
        }
        return userLoginSessionMap;
    }

    public static String autoChangePassword(HttpServletRequest request, HttpServletResponse response) {
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        String userName = request.getParameter("USERNAME");
        Timestamp now = UtilDateTime.nowTimestamp();
        Integer reqToChangePwdInDays = EntityUtilProperties.getPropertyAsInteger("security", "user.change.password.days", 0);
        Integer passwordNoticePeriod = EntityUtilProperties.getPropertyAsInteger("security", "user.change.password.notification.days", 0);
        if (reqToChangePwdInDays > 0) {
            List<GenericValue> passwordHistories = null;
            try {
                passwordHistories = EntityQuery.use(delegator).from("UserLoginPasswordHistory").where("userLoginId", userName).queryList();
            } catch (GenericEntityException e) {
                Debug.logError(e, "Cannot get user's password history record: " + e.getMessage(), MODULE);
            }
            if (UtilValidate.isNotEmpty(passwordHistories)) {
                GenericValue passwordHistory = EntityUtil.getFirst(EntityUtil.filterByDate(passwordHistories));
                Timestamp passwordCreationDate = passwordHistory.getTimestamp("fromDate");
                Integer passwordValidDays = reqToChangePwdInDays - passwordNoticePeriod; // Notification starts after days.
                Timestamp startNotificationFromDate = UtilDateTime.addDaysToTimestamp(passwordCreationDate, passwordValidDays);
                Timestamp passwordExpirationDate = UtilDateTime.addDaysToTimestamp(passwordCreationDate, reqToChangePwdInDays);
                if (now.after(startNotificationFromDate)) {
                    if (now.after(passwordExpirationDate)) {
                        Map<String, String> messageMap = UtilMisc.toMap("passwordExpirationDate", passwordExpirationDate.toString());
                        String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.password_expired_message", messageMap,
                                UtilHttp.getLocale(request));
                        request.setAttribute("_ERROR_MESSAGE_", errMsg);
                        return "requirePasswordChange";
                    } else {
                        Map<String, String> messageMap = UtilMisc.toMap("passwordExpirationDate", passwordExpirationDate.toString());
                        String errMsg = UtilProperties.getMessage(RESOURCE, "loginevents.password_expiration_alert", messageMap,
                                UtilHttp.getLocale(request));
                        request.setAttribute("_EVENT_MESSAGE_", errMsg);
                        return "success";
                    }
                }
            }
        }
        return "success";
    }

    /**
     * Return true if userLogin has not been disabled
     * @param userLogin
     * @return boolean
     */
    public static boolean isUserLoginActive(GenericValue userLogin) {
        return !"N".equals(userLogin.getString("enabled")) && UtilValidate.isEmpty(userLogin.getString("disabledBy"));
    }
}
