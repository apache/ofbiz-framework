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
package org.apache.ofbiz.ws.rs.security.auth;

import java.io.IOException;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;

import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.UtilMisc;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.entity.util.EntityUtilProperties;
import org.apache.ofbiz.security.Security;
import org.apache.ofbiz.security.login.MfaServices;
import org.apache.ofbiz.service.GenericServiceException;
import org.apache.ofbiz.service.LocalDispatcher;
import org.apache.ofbiz.service.ServiceUtil;
import org.apache.ofbiz.ws.rs.annotation.AuthToken;
import org.apache.ofbiz.ws.rs.common.AuthenticationScheme;
import org.apache.ofbiz.ws.rs.util.RestApiUtil;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;


/**
 * JAX-RS request filter that authenticates the HTTP Basic credentials sent to the endpoints annotated with
 * {@link AuthToken} and checks the base permission of the requested API group. On success the {@code userLogin} is stored as
 * a request attribute; otherwise the request ends with HTTP 401 when there is no Basic header and 403 when access is denied.
 */
@AuthToken
@Provider
public class HttpBasicAuthFilter implements ContainerRequestFilter {

    private static final String MODULE = HttpBasicAuthFilter.class.getName();

    @Context
    private ResourceInfo resourceInfo;

    @Context
    private HttpServletRequest httpRequest;

    @Context
    private ServletContext servletContext;

    private static final String REALM = "OFBiz";

    /**
     * {@inheritDoc}
     *
     * <p>Validates the {@code Authorization} header as HTTP Basic Auth by
     * decoding the Base64 credentials and authenticating the username and
     * password against OFBiz user logins.</p>
     *
     * <p>Aborts with HTTP 401 Unauthorized if the header is absent or not
     * Basic Auth. Aborts with HTTP 401 if authentication fails with a
     * {@link ForbiddenException}. On success, the request proceeds to the
     * token issuance endpoint.</p>
     */
    @Override
    public void filter(ContainerRequestContext requestContext) throws IOException {
        String authorizationHeader = requestContext.getHeaderString(HttpHeaders.AUTHORIZATION);
        if (!isBasicAuth(authorizationHeader)) {
            abortWithUnauthorized(requestContext, false, "Unauthorized: Access is denied due to invalid or absent Authorization header");
            return;
        }
        String[] tokens = (new String(Base64.getDecoder().decode(authorizationHeader.split(" ")[1]), "UTF-8")).split(":");
        final String username = tokens[0];
        final String password = tokens[1];

        String apiGroupPath = requestContext.getUriInfo().getPathParameters().getFirst("apiGroupPath");
        if (apiGroupPath == null) {
            apiGroupPath = "api";
        }
        String validatedApiGroupPath = RestApiUtil.validateApiGroupPath(apiGroupPath);
        if (UtilValidate.isEmpty(validatedApiGroupPath)) {
            abortWithUnauthorized(requestContext, true, "Access Denied: Unknown api.");
        }
        try {
            authenticate(username, password, validatedApiGroupPath);
        } catch (ForbiddenException fe) {
            abortWithUnauthorized(requestContext, true, "Access Denied: " + fe.getMessage());
        }

    }

        private boolean isBasicAuth(String authorizationHeader) {
        return authorizationHeader != null
                && authorizationHeader.regionMatches(true, 0, AuthenticationScheme.BASIC.getScheme() + " ", 0, AuthenticationScheme.BASIC.getScheme().length() + 1);
    }

    private void abortWithUnauthorized(ContainerRequestContext requestContext, boolean isAuthHeaderPresent, String message) {
        if (!isAuthHeaderPresent) {
            requestContext.abortWith(
                    RestApiUtil.errorBuilder(Response.Status.UNAUTHORIZED.getStatusCode(), Response.Status.UNAUTHORIZED.getReasonPhrase(), message)
                            .header(HttpHeaders.WWW_AUTHENTICATE, AuthenticationScheme.BASIC.getScheme() + " realm=\"" + REALM + "\"").build());
        } else {
            requestContext
                    .abortWith(RestApiUtil.error(Response.Status.FORBIDDEN.getStatusCode(), Response.Status.FORBIDDEN.getReasonPhrase(), message));
        }
    }

    private void authenticate(String userName, String password, String validatedApiGroupPath) throws ForbiddenException {
        Map<String, Object> result = null;
        LocalDispatcher dispatcher = (LocalDispatcher) servletContext.getAttribute("dispatcher");
        Delegator delegator = (Delegator) servletContext.getAttribute("delegator");
        // Normalize the same way LoginServices.userLogin() normalizes it before looking the account up,
        // so an enrolled account is still recognized here regardless of letter case (see LoginWorker.login()
        // for the same fix on the browser login path).
        String userNameForMfaCheck = "true".equalsIgnoreCase(
                EntityUtilProperties.getPropertyValue("security", "username.lowercase", delegator))
                ? userName.toLowerCase(Locale.getDefault())
                : userName;
        boolean mfaEnabled = Boolean.parseBoolean(EntityUtilProperties.getPropertyValue("security",
                "security.login.authFactor.enable", "false", delegator))
                || MfaServices.hasActiveFactor(delegator, userNameForMfaCheck);
        String loginService = mfaEnabled ? "userLoginMfaPending" : "userLogin";
        // userLoginMfaPending must receive plain username/password, not login.username/login.password:
        // those keys also carry a special meaning to ServiceDispatcher.checkAuth(), which treats their
        // presence as a request to pre-authenticate the caller by invoking the configured auth service
        // (plain "userLogin", serviceengine.xml) before the target service runs at all. For any OTHER
        // target service that bypass runs the full, non-deferred login -- committing successiveFailedLogins
        // reset, hasLoggedOut and UserLoginHistory for this account immediately, even though the real,
        // deferred userLoginMfaPending call right after it still correctly held all of that back pending
        // MFA. Passing only username/password here avoids triggering that bypass, exactly as the browser
        // login flow already does for this same service (see LoginWorker.login()).
        Map<String, Object> loginContext = mfaEnabled
                ? UtilMisc.toMap("username", userName, "password", password, "locale", httpRequest.getLocale())
                : UtilMisc.toMap("login.username", userName, "login.password", password, "locale", httpRequest.getLocale());
        try {
            result = dispatcher.runSync(loginService, loginContext);
        } catch (GenericServiceException e) {
            Debug.logError(e, "Error calling userLogin service", MODULE);
            throw new ForbiddenException(e.getMessage());
        }
        if (!ServiceUtil.isSuccess(result)) {
            Debug.logError(ServiceUtil.getErrorMessage(result), MODULE);
            throw new ForbiddenException(ServiceUtil.getErrorMessage(result));
        }

        String securityGroupPermission = RestApiUtil.getApiGroupBasePermission((Delegator) servletContext.getAttribute("delegator"),
                validatedApiGroupPath);

        if (UtilValidate.isEmpty(securityGroupPermission)) {
            String errorMsg = String.format("No SecurityGroup configured for api: [%s]. Access denied.", validatedApiGroupPath);
            Debug.logInfo(errorMsg, MODULE);
            throw new ForbiddenException(errorMsg);
        }

        Security security = (Security) servletContext.getAttribute("security");
        if (security != null && !security.hasPermission(securityGroupPermission, (GenericValue) result.get("userLogin"))) {
            String errorMsg = String.format("The specified user has no base permission to use api: [%s].", validatedApiGroupPath);
            Debug.logInfo(errorMsg, MODULE);
            throw new ForbiddenException(errorMsg);
        }

        GenericValue userLogin = (GenericValue) result.get("userLogin");
        httpRequest.setAttribute("userLogin", userLogin);
    }
}
