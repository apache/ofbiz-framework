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
package org.apache.ofbiz.testtools.report;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Plain data holder serialized to {@code manifest.json} by {@link TestReportArchiver} and read
 * back by {@link TestReportPurgePlanner}, via {@link org.apache.ofbiz.base.lang.JSON}'s
 * Jackson-backed bean (de)serialization. Field/getter names form the manifest schema.
 */
public final class TestRunManifest {

    private String runId;
    private String suiteName;
    private String archivedAt;
    private String gradleTask;
    private String outcome;
    private String gitCommit;
    private String gitBranch;
    private Counts counts;
    private String resultsLocation;
    private Map<String, String> artifacts = new LinkedHashMap<>();
    private String trigger = "gradle";
    private Map<String, String> paramsUsed = new LinkedHashMap<>();

    /**
     * {@return the run ID, built from the archive date, time and suite name}
     */
    public String getRunId() {
        return runId;
    }

    /**
     * Sets the run ID.
     * @param runId the run ID, built from the archive date, time and suite name
     */
    public void setRunId(String runId) {
        this.runId = runId;
    }

    /**
     * {@return the name of the suite that ran}
     */
    public String getSuiteName() {
        return suiteName;
    }

    /**
     * Sets the suite name.
     * @param suiteName the name of the suite that ran
     */
    public void setSuiteName(String suiteName) {
        this.suiteName = suiteName;
    }

    /**
     * {@return when the run was archived, as an ISO-8601 instant}
     */
    public String getArchivedAt() {
        return archivedAt;
    }

    /**
     * Sets the archive time.
     * @param archivedAt when the run was archived, as an ISO-8601 instant
     */
    public void setArchivedAt(String archivedAt) {
        this.archivedAt = archivedAt;
    }

    /**
     * {@return the task that ran, or {@code "api"} for a run started through the test execution API}
     */
    public String getGradleTask() {
        return gradleTask;
    }

    /**
     * Sets the task that ran.
     * @param gradleTask the task that ran, or {@code "api"} for a run started through the test execution API
     */
    public void setGradleTask(String gradleTask) {
        this.gradleTask = gradleTask;
    }

    /**
     * {@return the run's outcome, {@code PASSED}, {@code FAILED} or {@code UNKNOWN}}
     */
    public String getOutcome() {
        return outcome;
    }

    /**
     * Sets the outcome.
     * @param outcome the run's outcome, {@code PASSED}, {@code FAILED} or {@code UNKNOWN}
     */
    public void setOutcome(String outcome) {
        this.outcome = outcome;
    }

    /**
     * {@return the abbreviated commit hash the run was made on, or {@code "unknown"}}
     */
    public String getGitCommit() {
        return gitCommit;
    }

    /**
     * Sets the git commit.
     * @param gitCommit the abbreviated commit hash the run was made on, or {@code "unknown"}
     */
    public void setGitCommit(String gitCommit) {
        this.gitCommit = gitCommit;
    }

    /**
     * {@return the branch the run was made on, or {@code "unknown"}}
     */
    public String getGitBranch() {
        return gitBranch;
    }

    /**
     * Sets the git branch.
     * @param gitBranch the branch the run was made on, or {@code "unknown"}
     */
    public void setGitBranch(String gitBranch) {
        this.gitBranch = gitBranch;
    }

    /**
     * {@return the pass, fail and skip totals}
     */
    public Counts getCounts() {
        return counts;
    }

    /**
     * Sets the test counts.
     * @param counts the pass, fail and skip totals
     */
    public void setCounts(Counts counts) {
        this.counts = counts;
    }

    /**
     * {@return the absolute path of the archived run folder}
     */
    public String getResultsLocation() {
        return resultsLocation;
    }

    /**
     * Sets the results location.
     * @param resultsLocation the absolute path of the archived run folder
     */
    public void setResultsLocation(String resultsLocation) {
        this.resultsLocation = resultsLocation;
    }

    /**
     * {@return the archived artifacts, keyed by kind ({@code junitXml}, {@code htmlReport}), with their paths relative to the run folder}
     */
    public Map<String, String> getArtifacts() {
        return artifacts;
    }

    /**
     * Sets the archived artifacts.
     * @param artifacts the archived artifacts, keyed by kind ({@code junitXml}, {@code htmlReport}), with their paths relative to the run folder
     */
    public void setArtifacts(Map<String, String> artifacts) {
        this.artifacts = artifacts;
    }

    /**
     * {@return what started the run, {@code "gradle"} (the default) or {@code "api"}}
     */
    public String getTrigger() {
        return trigger;
    }

    /**
     * Sets the trigger.
     * @param trigger what started the run, {@code "gradle"} (the default) or {@code "api"}
     */
    public void setTrigger(String trigger) {
        this.trigger = trigger;
    }

    /**
     * {@return the test parameters the run was given, empty for a gradle run}
     */
    public Map<String, String> getParamsUsed() {
        return paramsUsed;
    }

    /**
     * Sets the test parameters used.
     * @param paramsUsed the test parameters the run was given, empty for a gradle run
     */
    public void setParamsUsed(Map<String, String> paramsUsed) {
        this.paramsUsed = paramsUsed;
    }

    /** Pass/fail/skip totals for one archived run. */
    public static final class Counts {
        private int total;
        private int passed;
        private int failed;
        private int skipped;

        /** Creates all-zero counts; used when the manifest is read back from JSON. */
        public Counts() {
        }

        /**
         * Creates counts with the given totals.
         * @param total the number of tests run
         * @param passed the number of tests that passed
         * @param failed the number of tests that failed or ended in an error
         * @param skipped the number of tests skipped
         */
        public Counts(int total, int passed, int failed, int skipped) {
            this.total = total;
            this.passed = passed;
            this.failed = failed;
            this.skipped = skipped;
        }

        /**
         * {@return the number of tests run}
         */
        public int getTotal() {
            return total;
        }

        /**
         * Sets the total.
         * @param total the number of tests run
         */
        public void setTotal(int total) {
            this.total = total;
        }

        /**
         * {@return the number of tests that passed}
         */
        public int getPassed() {
            return passed;
        }

        /**
         * Sets the passed count.
         * @param passed the number of tests that passed
         */
        public void setPassed(int passed) {
            this.passed = passed;
        }

        /**
         * {@return the number of tests that failed or ended in an error}
         */
        public int getFailed() {
            return failed;
        }

        /**
         * Sets the failed count.
         * @param failed the number of tests that failed or ended in an error
         */
        public void setFailed(int failed) {
            this.failed = failed;
        }

        /**
         * {@return the number of tests skipped}
         */
        public int getSkipped() {
            return skipped;
        }

        /**
         * Sets the skipped count.
         * @param skipped the number of tests skipped
         */
        public void setSkipped(int skipped) {
            this.skipped = skipped;
        }
    }
}
