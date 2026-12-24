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


import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.GeneralException;
import org.apache.ofbiz.base.util.UtilProperties;
import org.apache.ofbiz.base.util.StringUtil;
import org.apache.ofbiz.base.util.UtilMisc;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.GenericEntityException;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.entity.condition.EntityCondition;
import org.apache.ofbiz.entity.condition.EntityOperator;
import org.apache.ofbiz.entity.util.EntityQuery;
import org.apache.ofbiz.entity.util.EntityUtil;
import org.apache.ofbiz.service.ServiceUtil;
import org.apache.ofbiz.webapp.control.JWTManager;

/**
 * A <code>Security</code> util.
 */
public final class SecurityUtil {

    private static final String MODULE = SecurityUtil.class.getName();

    /** JWT purpose claim value for a token that authorizes a full login session. */
    public static final String JWT_PURPOSE_LOGIN = "login";
    /** JWT purpose claim value for a token that only authorizes resetting a forgotten password. */
    public static final String JWT_PURPOSE_PASSWORD_RESET = "password_reset";

    private static final List<String> ADMIN_PERMISSIONS = UtilMisc.toList(
            "IMPERSONATE_ADMIN",
            "ARTIFACT_INFO_VIEW",
            "SERVICE_MAINT",
            "ENTITY_MAINT",
            "UTIL_CACHE_VIEW",
            "UTIL_DEBUG_VIEW");

    /**
     * Return true if given userLogin possess at least one of the adminPermission
     * @param delegator the delegator used to read the user's permissions
     * @param userLoginId the user login to check; {@code false} is returned when it is empty or the lookup fails
     * @return boolean
     */
    public static boolean hasUserLoginAdminPermission(Delegator delegator, String userLoginId) {
        if (UtilValidate.isEmpty(userLoginId)) return false;
        try {
            return EntityQuery.use(delegator)
                    .from("UserLoginAndPermission")
                    .where(EntityCondition.makeCondition(
                            EntityCondition.makeCondition("userLoginId", userLoginId),
                            EntityCondition.makeCondition("permissionId", EntityOperator.IN, ADMIN_PERMISSIONS)))
                    .filterByDate("fromDate", "thruDate", "permissionFromDate", "permissionThruDate")
                    .queryCount() != 0;
        } catch (GenericEntityException e) {
            Debug.logError("Failed to resolve user permissions", MODULE);
        }
        return false;
    }

    /**
     * Return the list of missing permission, if toUserLoginId has more permission thant userLoginId, emptyList either.
     * @param delegator the delegator used to read the users' permissions
     * @param userLoginId the user login whose permissions are the reference, for example the one impersonating
     * @param toUserLoginId the user login whose permissions are compared, for example the one being impersonated
     * @return List
     */
    public static List<String> hasUserLoginMorePermissionThan(Delegator delegator, String userLoginId, String toUserLoginId) {
        ArrayList<String> returnList = new ArrayList<>();
        if (UtilValidate.isEmpty(userLoginId) || UtilValidate.isEmpty(toUserLoginId)) return returnList;
        List<String> userLoginPermissionIds;
        List<String> toUserLoginPermissionIds;
        try {
            userLoginPermissionIds = EntityUtil.getFieldListFromEntityList(
                    EntityQuery.use(delegator)
                            .from("UserLoginAndPermission")
                            .where("userLoginId", userLoginId)
                            .filterByDate("fromDate", "thruDate", "permissionFromDate", "permissionThruDate")
                            .queryList(), "permissionId", true);
            toUserLoginPermissionIds = EntityUtil.getFieldListFromEntityList(
                    EntityQuery.use(delegator)
                            .from("UserLoginAndPermission")
                            .where("userLoginId", toUserLoginId)
                            .filterByDate("fromDate", "thruDate", "permissionFromDate", "permissionThruDate")
                            .queryList(), "permissionId", true);
        } catch (GenericEntityException e) {
            Debug.logError("Failed to resolve user permissions", MODULE);
            return returnList;
        }

        if (UtilValidate.isEmpty(userLoginPermissionIds)) return toUserLoginPermissionIds;
        if (UtilValidate.isEmpty(toUserLoginPermissionIds)) return returnList;

        //Resolve all ADMIN permissions associated with the origin user
        List<String> adminPermissions = userLoginPermissionIds.stream()
                .filter(perm -> perm.endsWith("_ADMIN"))
                .map(perm -> StringUtil.replaceString(perm, "_ADMIN", ""))
                .collect(Collectors.toList());

        // if toUserLoginPermissionIds contains at least one permission that is not in admin permission or userLoginPermissionIds
        // return the list of missing permission
        return toUserLoginPermissionIds.stream()
                .filter(perm ->
                        !userLoginPermissionIds.contains(perm)
                        && !checkMultiLevelAdminPermissionValidity(adminPermissions, perm))
                .collect(Collectors.toList());
    }

    /**
     * Return {@code true} if the given user login is a system account. System accounts can only be used for
     * service authentication, never for an interactive login.
     * @param userLogin the user login to check, may be {@code null}
     * @return {@code true} when the user login is not {@code null} and its {@code isSystem} flag is "Y"
     */
    public static boolean isSystemUserLogin(GenericValue userLogin) {
        return userLogin != null && "Y".equalsIgnoreCase(userLogin.getString("isSystem"));
    }

    /**
     * Return {@code true} if the given user login is enabled. A user login is enabled unless its
     * {@code enabled} flag is explicitly "N"; a {@code null} user login is never enabled.
     * @param userLogin the user login to check, may be {@code null}
     * @return {@code true} when the user login is not {@code null} and its {@code enabled} flag is not "N"
     */
    public static boolean isUserLoginEnabled(GenericValue userLogin) {
        return userLogin != null && !"N".equalsIgnoreCase(userLogin.getString("enabled"));
    }

    /**
     * Return {@code true} if the given user login is active: enabled and not disabled by an administrator.
     * A {@code null} user login is never active.
     * @param userLogin the user login to check, may be {@code null}
     * @return {@code true} when the user login is enabled and its {@code disabledBy} field is empty
     */
    public static boolean isUserLoginActive(GenericValue userLogin) {
        return isUserLoginEnabled(userLogin) && UtilValidate.isEmpty(userLogin.getString("disabledBy"));
    }

    /**
     * Return {@code true} if an admin permission is valid for the given list of permissions.
     * @param permissionIds List of admin permission value without "_ADMIN" suffix
     * @param permission permission to be checked with its suffix
     */
    static boolean checkMultiLevelAdminPermissionValidity(List<String> permissionIds, String permission) {
        while (permission.contains("_")) {
            permission = permission.substring(0, permission.lastIndexOf("_"));
            if (permissionIds.contains(permission)) return true;
        }
        return false;
    }

    /**
     * Checks that the given file is within one of the directories listed in
     * {@code content.data.local.file.allowed.paths} (security.properties).
     * Use {@code ${ofbiz.home}} as a portable placeholder for the OFBiz home directory.
     * @param file the file to check
     * @throws GeneralException when the file is not within an allowed directory or its path cannot be resolved
     */
    public static void checkLocalFileAllowList(File file) throws GeneralException {
        try {
            String canonicalFilePath = file.getCanonicalPath();
            String ofbizHome = System.getProperty("ofbiz.home");
            String allowedPathsStr = UtilProperties.getPropertyValue("security",
                    "content.data.local.file.allowed.paths", "${ofbiz.home}");
            if (UtilValidate.isNotEmpty(allowedPathsStr)) {
                boolean inAllowedPath = false;
                for (String allowedPath : allowedPathsStr.split(",")) {
                    allowedPath = allowedPath.trim().replace("${ofbiz.home}", ofbizHome);
                    if (UtilValidate.isEmpty(allowedPath)) {
                        continue;
                    }
                    String canonicalAllowedDir = new File(allowedPath).getCanonicalPath();
                    if (canonicalFilePath.startsWith(canonicalAllowedDir + File.separator)
                            || canonicalFilePath.equals(canonicalAllowedDir)) {
                        inAllowedPath = true;
                        break;
                    }
                }
                if (!inAllowedPath) {
                    throw new GeneralException("Access to file denied: path is not within an allowed directory");
                }
            }
        } catch (IOException e) {
            throw new GeneralException("Unable to validate file path: " + e.getMessage());
        }
    }

    /**
     * Checks that the given file is within one of the subdirectories listed in
     * {@code content.data.ofbiz.file.allowed.paths} (security.properties), relative to the OFBiz
     * home directory. The check uses canonical paths (resolving symlinks on both sides), so
     * EFS/Docker volume mounts on allowed subdirectories are handled correctly. A preliminary
     * "must be under ofbiz.home" canonical check is intentionally absent: when an allowed
     * subdirectory (e.g. {@code runtime/}) is a mount point, the file's canonical path diverges
     * from {@code canonicalHome}, but the per-allowed-path comparison below still passes because
     * it resolves both sides through the mount. Path traversal via {@code ../} is still blocked.
     * An empty or missing setting means the default list is used.
     *
     * @param file  the file to check
     * @return the canonical file, which callers should use for the actual file access
     * @throws GeneralException when the file is not within an allowed directory
     */
    public static File checkOfbizFileAllowList(File file) throws GeneralException {
        return checkOfbizFileAllowList(file, UtilProperties.getPropertyValue("security",
                "content.data.ofbiz.file.allowed.paths", "applications/,themes/,plugins/,runtime/"));
    }

    /**
     * Checks that the given file is within one of the comma-separated subdirectories in {@code allowedPaths},
     * each relative to the OFBiz home directory. The check uses canonical paths (resolving symlinks on both
     * sides), so EFS/Docker volume mounts on allowed subdirectories are handled correctly. Path traversal via
     * {@code ../} is blocked.
     *
     * @param file  the file to check
     * @param allowedPaths  comma-separated subdirectories relative to ofbiz.home, no leading slashes
     * @return the canonical file, which callers should use for the actual file access
     * @throws GeneralException when the file is not within an allowed directory
     */
    public static File checkOfbizFileAllowList(File file, String allowedPaths) throws GeneralException {
        try {
            String canonicalHome = new File(System.getProperty("ofbiz.home")).getCanonicalPath();
            String canonicalFilePath = file.getCanonicalPath();
            for (String relPath : allowedPaths.split(",")) {
                relPath = relPath.trim().replaceAll("^/+", "");
                if (UtilValidate.isEmpty(relPath)) {
                    continue;
                }
                String canonicalAllowedDir = new File(canonicalHome, relPath).getCanonicalPath();
                if (canonicalFilePath.startsWith(canonicalAllowedDir + File.separator)
                        || canonicalFilePath.equals(canonicalAllowedDir)) {
                    return new File(canonicalFilePath);
                }
            }
            throw new GeneralException("Access to file denied: path is not within an allowed directory");
        } catch (IOException e) {
            throw new GeneralException("Unable to validate file path: " + e.getMessage());
        }
    }

    /**
     * Return a JWToken for authenticate a userLogin with salt the token by userLoginId and currentPassword.
     * The token is scoped to {@link #JWT_PURPOSE_LOGIN}, so it may be used to establish a full login session.
     * @param delegator the delegator used to read the user login and the JWT settings
     * @param userLoginId the user login the token is for; it must exist
     * @return the signed token, valid for the {@code security.jwt.token.expireTime} default lifetime
     * @throws GenericEntityException when the user login cannot be read
     */
    public static String generateJwtToAuthenticateUserLogin(Delegator delegator, String userLoginId)
            throws GenericEntityException {
        return generateJwtToAuthenticateUserLogin(delegator, userLoginId, JWT_PURPOSE_LOGIN);
    }

    /**
     * Return a JWToken for authenticate a userLogin with salt the token by userLoginId and currentPassword,
     * scoped to the given purpose (e.g. {@link #JWT_PURPOSE_LOGIN} or {@link #JWT_PURPOSE_PASSWORD_RESET}) so
     * it is only accepted where that purpose is expected.
     * @param delegator the delegator used to read the user login and the JWT settings
     * @param userLoginId the user login the token is for; it must exist
     * @param purpose the value of the token's {@code purpose} claim
     * @return the signed token, valid for the {@code security.jwt.token.expireTime} default lifetime
     * @throws GenericEntityException when the user login cannot be read
     */
    public static String generateJwtToAuthenticateUserLogin(Delegator delegator, String userLoginId, String purpose)
            throws GenericEntityException {
        GenericValue userLogin = EntityQuery.use(delegator).from("UserLogin").where("userLoginId", userLoginId).queryOne();
        Map<String, String> claims = UtilMisc.toMap("userLoginId", userLogin.getString("userLoginId"), "purpose", purpose);
        return JWTManager.createJwt(delegator, claims,
                userLogin.getString("userLoginId") + userLogin.getString("currentPassword"), -1);
    }

    /**
     * For a jwtToken and userLoginId check the coherence between them, for a token scoped to {@link #JWT_PURPOSE_LOGIN}.
     * @param delegator the delegator used to read the user login and the JWT settings
     * @param userLoginId the user login the token must belong to
     * @param jwtToken the token to check
     * @return {@code true} when the token is valid, was issued for this user login and its current password, and has
     *     the login purpose
     */
    public static boolean authenticateUserLoginByJWT(Delegator delegator, String userLoginId, String jwtToken) {
        return authenticateUserLoginByJWT(delegator, userLoginId, jwtToken, JWT_PURPOSE_LOGIN);
    }

    /**
     * For a jwtToken and userLoginId check the coherence between them, and that the token was issued for the
     * given purpose. A token issued for one purpose (e.g. resetting a forgotten password) must never be accepted
     * for another (e.g. establishing a full login session).
     * @param delegator the delegator used to read the user login and the JWT settings
     * @param userLoginId the user login the token must belong to
     * @param jwtToken the token to check
     * @param purpose the purpose the token's {@code purpose} claim must have
     * @return {@code true} when the token is valid, was issued for this user login and its current password, and has
     *     the given purpose; {@code false} otherwise, when the user login cannot be read or has no current password
     */
    public static boolean authenticateUserLoginByJWT(Delegator delegator, String userLoginId, String jwtToken, String purpose) {
        if (UtilValidate.isNotEmpty(jwtToken)) {
            try {
                GenericValue userLogin = EntityQuery.use(delegator).from("UserLogin").where("userLoginId", userLoginId).queryOne();
                if (userLogin != null && UtilValidate.isNotEmpty(userLogin.getString("currentPassword"))) {
                    Map<String, Object> claims = JWTManager.validateToken(delegator, jwtToken,
                            userLogin.getString("userLoginId") + userLogin.getString("currentPassword"));
                    return (!ServiceUtil.isError(claims)) && userLoginId.equals(claims.get("userLoginId"))
                            && purpose.equals(claims.get("purpose"));
                }
            } catch (GenericEntityException e) {
                Debug.logWarning("failed to validate a jwToken for user " + userLoginId, MODULE);
            }
        }
        return false;
    }

}
