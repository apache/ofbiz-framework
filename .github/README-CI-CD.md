# GitHub CI/CD Configuration

## Workflows

- `gradle.yml`  
  `framework` job: builds, tests and starts the framework alone. `build` job: checks (style, Javadoc) and tests with `ofbiz-applications` and `ofbiz-plugins`  
  → Trigger: push / PR on `trunk` and `release*`

- `codeql-analysis.yml`  
  Security analysis (Java + JavaScript)  
  → Trigger: push / PR (except Dependabot PRs) + weekly on `trunk` and `release*`, skipped when only documentation or setup files change

- `docker-image.yml`  
  Build and push images to `ghcr.io/apache/ofbiz`, only if the `DO_DOCKER_PUSH` variable is `true`  
  → Trigger: push on `trunk` / `release*` + tags; a new push cancels the running build of the same branch

- `dependency-review.yml`  
  Vulnerability scanning for dependencies in PRs  
  → Trigger: all PRs

- `scorecard.yml`  
  OpenSSF security scorecard  
  → Trigger: `trunk` + weekly

- `asf-allowlist-check.yml`
  Verifies all GitHub Actions refs are on the ASF allowlist
  → Trigger: push / PR on `.github/` path

- `pr-type-label.yml`
  Sets the type label (`bug`, `enhancement`, `feature`, `documentation`) of a PR from its title prefix (Fixed, Improved, Implemented, Documented), so that `release.yml` can group the release notes, and the `dependencies` label to the PRs titled "Bump ...", and the `release_branch` label to the PRs to a `release*` branch (removed if a PR is retargeted to `trunk`)
  → Trigger: completion of `pr-label-signal.yml` (workflow_run) + manual run to label merged PRs

- `pr-label-signal.yml`
  Does nothing but run, with no permissions, so that `pr-type-label.yml` runs after it with the write token it needs to label PRs from forks. ASF Infra disabled `pull_request_target` (see the [ASF GitHub Actions policy](https://infra.apache.org/github-actions-policy.html))
  → Trigger: PR opened, reopened, retitled or retargeted on `trunk` and `release*`, except Dependabot PRs

### Workflow behavior

- `push` → uses the workflow from the target branch  
- `pull_request` → uses the workflow from the source branch  
- `workflow_run` → always uses the workflow from `trunk` (default branch)
- `schedule` → always uses `trunk`

Workflows are maintained on all branches (`trunk` and `release*`) using the same triggers.

New branches inherit workflow files from `trunk` at creation time.

`scorecard.yml` runs only on `trunk` (default branch).

## Release notes

`release.yml` configures the release notes GitHub generates: PRs are grouped by their type label, and Dependabot PRs and PRs labeled `dependencies` are left out.

PRs labeled `cve` are listed under Security fixes and the other PRs labeled `security` under Security hardening. These labels are set by hand: `cve` only once the CVE is announced, then the release notes of the release can be generated again, and `security` by the committer for security hardening without a CVE.

PRs that change or remove a public API (a public class, method or signature that code outside OFBiz may use) are labeled `api-change` by hand by the committer, and are listed under API changes so that upgraders find them. The same PR adds the upgrade steps to `UPGRADING.md` (framework and themes) or `applications/UPGRADING.md`. A PR labeled `cve` or `security` stays in its security section.

GitHub reads `release.yml` from the tag being released, so it must be on the release branch before the tag is created.

To label the PRs merged before `pr-type-label.yml` existed, run it manually from the Actions tab with the date of the previous release, first as a dry run.

## Dependabot

Read **only from `trunk`**.

Updates are checked weekly. The minor and patch updates of each ecosystem and branch are grouped in a single PR; major updates get their own PR.

Updates:
- GitHub Actions
- Docker base images
- Gradle dependencies
- NPM (`themes/common-theme/.../js`)

Each ecosystem includes:
- one configuration for `trunk`
- one configuration for each `release*` branch

## New release branch checklist

Before creating a new release branch from `trunk`, update `dependabot.yml` (on `trunk`) by adding a `target-branch` entry for:
- gradle
- npm
- github-actions
- docker

Give each of these entries the `labels` of the existing release branch entries (`dependencies`, the ecosystem label and `release_branch`).

Then create the release branch.

Dependabot will automatically keep the new branch up to date.