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
package org.apache.ofbiz.webtools.secret;

import java.util.Objects;

/**
 * Immutable value object describing a single secret management audit event.
 *
 * <p>Build via {@link #builder()}. Only {@code action} and {@code outcome} are
 * required; all other fields are nullable and omitted when not applicable to the
 * call site. {@code deploymentMode} is intentionally absent — it is set by
 * {@link SecretAuditLogger} from its own static final so call sites cannot pass
 * a stale or wrong value.</p>
 *
 * <p><strong>Security invariant:</strong> this record never holds a secret value,
 * vault path, or authentication credential. {@code secretKeyRef} is the logical
 * key name only (e.g. {@code jdbc-password.default}).</p>
 *
 * @param userLoginId Null for scheduler/system jobs that have no login session.
 * @param clientIpAddress Null for non-HTTP call sites (scheduler jobs, runSync calls).
 * @param secretKeyRef Logical key name — e.g. {@code jdbc-password.default}. Never a vault path or ARN.
 * @param secretTarget {@code SYSTEM_PROPERTY | PASSWORDS_FILE | UNKNOWN}
 * @param action Required. One of the action values defined in the audit taxonomy (Section 4 of the design).
 * @param accessMode {@code PROVIDER_CALL | CACHE_HIT | FALLBACK_FILE | ENV_VAR | NOT_APPLICABLE}
 * @param providerType Active provider name at call time — from {@code SecretProviderFactory.getProviderName()}.
 * @param outcome Required. One of the outcome values defined in the audit taxonomy (Section 4 of the design).
 * @param errorCategory Null unless {@code outcome=FAILURE}. One of: {@code AUTH_FAILED | NETWORK_TIMEOUT | PROVIDER_ERROR | INVALID_CONFIG}
 * @param systemResourceId Nullable — populated for SYNC / STORE / ROTATION_POLL events against a SystemProperty row.
 * @param systemPropertyId Nullable — populated for SYNC / STORE / ROTATION_POLL events against a SystemProperty row.
 */
public record SecretAuditEvent(
        String userLoginId,
        String clientIpAddress,
        String secretKeyRef,
        String secretTarget,
        String action,
        String accessMode,
        String providerType,
        String outcome,
        String errorCategory,
        String systemResourceId,
        String systemPropertyId) {

    /**
     * {@return a new builder, with {@code accessMode} set to {@code NOT_APPLICABLE} and no other value}
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Builder of {@link SecretAuditEvent} instances. Fields that are not set stay {@code null}, except {@code accessMode}.
     */
    public static final class Builder {
        private String userLoginId;
        private String clientIpAddress;
        private String secretKeyRef;
        private String secretTarget;
        private String action;
        private String accessMode = "NOT_APPLICABLE";
        private String providerType;
        private String outcome;
        private String errorCategory;
        private String systemResourceId;
        private String systemPropertyId;

        private Builder() { }

        /**
         * Sets the user the event is attributed to.
         * @param v the user login ID, or {@code null} to let {@link SecretAuditLogger} use the current user of the delegator
         * @return this builder
         */
        public Builder userLoginId(String v) {
            userLoginId = v;
            return this;
        }
        /**
         * Sets the address the request came from.
         * @param v the client IP address, or {@code null} outside an HTTP request
         * @return this builder
         */
        public Builder clientIpAddress(String v) {
            clientIpAddress = v;
            return this;
        }
        /**
         * Sets the logical name of the secret.
         * @param v the key name, such as {@code jdbc-password.default}
         * @return this builder
         */
        public Builder secretKeyRef(String v) {
            secretKeyRef = v;
            return this;
        }
        /**
         * Sets where the secret is stored.
         * @param v the target, such as {@code SYSTEM_PROPERTY} or {@code PASSWORDS_FILE}
         * @return this builder
         */
        public Builder secretTarget(String v) {
            secretTarget = v;
            return this;
        }
        /**
         * Sets the audited action, which is required.
         * @param v the action, such as {@code STORE}, {@code SYNC} or {@code FLUSH_CACHE}
         * @return this builder
         */
        public Builder action(String v) {
            action = v;
            return this;
        }
        /**
         * Sets how the secret was accessed.
         * @param v the access mode, such as {@code PROVIDER_CALL}; {@code NOT_APPLICABLE} when this method is not called
         * @return this builder
         */
        public Builder accessMode(String v) {
            accessMode = v;
            return this;
        }
        /**
         * Sets the name of the secret provider that was active.
         * @param v the provider name
         * @return this builder
         */
        public Builder providerType(String v) {
            providerType = v;
            return this;
        }
        /**
         * Sets the outcome of the action, which is required.
         * @param v the outcome, such as {@code SUCCESS}, {@code FAILURE} or {@code DENIED}
         * @return this builder
         */
        public Builder outcome(String v) {
            outcome = v;
            return this;
        }
        /**
         * Sets the kind of error of a failed action.
         * @param v the error category, such as {@code PROVIDER_ERROR}
         * @return this builder
         */
        public Builder errorCategory(String v) {
            errorCategory = v;
            return this;
        }
        /**
         * Sets the resource of the {@code SystemProperty} record concerned.
         * @param v the {@code systemResourceId}
         * @return this builder
         */
        public Builder systemResourceId(String v) {
            systemResourceId = v;
            return this;
        }
        /**
         * Sets the property of the {@code SystemProperty} record concerned.
         * @param v the {@code systemPropertyId}
         * @return this builder
         */
        public Builder systemPropertyId(String v) {
            systemPropertyId = v;
            return this;
        }

        /**
         * Creates the event from the values set so far.
         * @return the event
         * @throws NullPointerException if the action or the outcome is not set
         */
        public SecretAuditEvent build() {
            Objects.requireNonNull(action, "SecretAuditEvent.action is required");
            Objects.requireNonNull(outcome, "SecretAuditEvent.outcome is required");
            return new SecretAuditEvent(userLoginId, clientIpAddress, secretKeyRef,
                    secretTarget, action, accessMode, providerType,
                    outcome, errorCategory, systemResourceId, systemPropertyId);
        }
    }
}
