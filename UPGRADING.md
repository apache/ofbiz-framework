<!--
Licensed to the Apache Software Foundation (ASF) under one
or more contributor license agreements.  See the NOTICE file
distributed with this work for additional information
regarding copyright ownership.  The ASF licenses this file
to you under the Apache License, Version 2.0 (the
"License"); you may not use this file except in compliance
with the License.  You may obtain a copy of the License at

http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing,
software distributed under the License is distributed on an
"AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
KIND, either express or implied.  See the License for the
specific language governing permissions and limitations
under the License.
-->

# Upgrading Apache OFBiz

This file lists what you need to change in your environment, configuration, custom code and data when you upgrade
the OFBiz framework and themes to a new major release. Each layer keeps its own notes, next to the code they describe:

* the framework and themes: this file
* the applications: [applications/UPGRADING.md](https://github.com/apache/ofbiz-applications/blob/trunk/UPGRADING.md)
  in the [ofbiz-applications](https://github.com/apache/ofbiz-applications) repository, with the application data
  model changes in
  [applications/datamodel/DATAMODEL_CHANGES.adoc](https://github.com/apache/ofbiz-applications/blob/trunk/datamodel/DATAMODEL_CHANGES.adoc)
* the plugins: [UPGRADING.md](https://github.com/apache/ofbiz-plugins/blob/trunk/UPGRADING.md) in the ofbiz-plugins
  repository

The complete list of pull requests that change or remove a public API is in the "API changes" section of the
[release notes](https://github.com/apache/ofbiz-framework/releases) GitHub generates for each release, from the
`api-change` label. The notes below explain what to do about the changes that need action, and also cover the few
that were committed without a pull request.

When a pull request changes or removes a public API, add its entry here (or in the applications or plugins file) in
the same pull request.

## Upgrading from 26.11 to the next major release (trunk)

### Configuration

* The JMS service engine, deprecated in 26.11, is removed
  ([OFBIZ-13829](https://issues.apache.org/jira/browse/OFBIZ-13829)): the `jms` engine, the `<jms-service>` element of
  `serviceengine.xml`, `enableJMS` in `service.properties`, the `OpenJMS` entry of `jndiservers.xml` and the JMS spec
  dependency. Services defined with `engine="jms"` no longer load.
* The JMS distributed entity cache clearing goes with it: the `distributedClear*` services are removed and
  `EntityCacheServices` keeps only the `clearAllEntityCaches` and `clearCacheLine*` services.
  `distributed-cache-clear-class-name` now defaults to `org.apache.ofbiz.entity.cache.EntityCacheInvalidator`, so a
  delegator with `distributed-cache-clear-enabled="true"` clears the caches of the other servers through the cache
  invalidation bus, which a provider plugin installs. Without a bus, caches are only cleared locally.
* The legacy JNDI datasource and transaction-manager support is removed
  ([OFBIZ-13943](https://issues.apache.org/jira/browse/OFBIZ-13943)): the `<jndi-jdbc>` datasource type, the
  `JNDITransactionFactory` transaction factory with its `<user-transaction-jndi>` and `<transaction-manager-jndi>`
  elements, and the `jndiservers.xml` and `jndi.properties` files. A datasource configured with `<jndi-jdbc>`, or an
  `entityengine.xml` that selects `JNDITransactionFactory`, no longer loads; use the default
  `GeronimoTransactionFactory` with an `<inline-jdbc>` connection pool. LDAP authentication and Tomcat's own naming
  context are unaffected.
* `freemarker-whitelist.properties` now lists only the Java and framework classes that templates may use through
  `Static` ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)). Each component lists its own classes
  in its `org/apache/ofbiz/<component>/freemarker-whitelist.properties` resource, and all the files are joined at
  startup. Entries you added to the framework file keep working. Entries you removed from it to narrow the whitelist
  come back from the component files: remove them from the file of the component that provides the class.
* The Tomcat SSO login option is removed ([OFBIZ-13963](https://issues.apache.org/jira/browse/OFBIZ-13963)): the
  `security.login.tomcat.sso` property no longer has any effect, and `OFBizRealm`, `HashedCredentialHandler`,
  `SimpleCredentialHandler` and `AuthenticationContext.METHOD_TOMCAT_SSO` are gone. To log users in from an external
  authentication solution or a reverse proxy, use `security.login.http.servlet.remoteuserlogin.allow`.
* `security.login.tomcat.sso.mfaTrusted`, which also applied to the remote user login, is renamed to
  `security.login.http.servlet.remoteuserlogin.mfaTrusted`
  ([OFBIZ-13963](https://issues.apache.org/jira/browse/OFBIZ-13963)). If you set it to `true`, in `security.properties`
  or in a `SystemProperty` record, set the new property instead; the old name is ignored, and the remote user login is
  then not trusted to have performed MFA.
* `http.request-map.list` in `url.properties` is now empty by default
  ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)). Its only entry was `viewShipmentLabel`, which the
  applications no longer have.
* `fileNameValidCharactersDuplicates` in `security.properties` no longer has any effect
  ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)). `SecuredUpload.isValidFileName` checked a file
  name against it, allowing parentheses, when the path contained the `image.management.url` of `catalog.properties`.
  Every file name is now checked against `fileNameValidCharacters`.
* The buffer size used to stream content to the browser is now `http.stream.buffersize` in `general.properties`
  ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)). It was `stream.buffersize` in the
  `content.properties` of the applications. If you changed it, set the new property instead; the default stays 8192.

### Custom code

* Removed: the `org.apache.ofbiz.service.jms` package, `JmsService` and `Server` of the service config model,
  `ServiceEngine.getJmsServiceByName` and `getJmsServices`, `LocalDispatcher.getJMSListenerFactory` and
  `getJMSListeneFactory`, `ServiceDispatcher.getJMSListenerFactory` and `ServiceDispatcher.enableJMS`.
  `EntityCacheServices` no longer implements `DistributedCacheClear`
  ([OFBIZ-13829](https://issues.apache.org/jira/browse/OFBIZ-13829)).
* Removed: `org.apache.ofbiz.entity.transaction.JNDITransactionFactory`, the `JndiJdbc`, `UserTransactionJndi` and
  `TransactionManagerJndi` entity config-model classes along with `Datasource.getJndiJdbc()`,
  `TransactionFactory.getUserTransactionJndi()` and `TransactionFactory.getTransactionManagerJndi()`, and the
  base-layer `org.apache.ofbiz.base.util.JNDIContextFactory` and `org.apache.ofbiz.base.config.JNDIConfigUtil`
  ([OFBIZ-13943](https://issues.apache.org/jira/browse/OFBIZ-13943)).
* Moved to the applications, as only they use them ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)):
  `UrlServletHelper.checkPathAlias`, now `org.apache.ofbiz.content.webapp.WebSitePathAliasWorker.checkPathAlias`, and
  `org.apache.ofbiz.webapp.SeoConfigUtil`, now `org.apache.ofbiz.product.category.SeoConfigUtil`.
  `HtmlWidgetRenderer.beginNamedBorder` now takes the request instead of the context path, and links to the source
  file through the control path of the request. `SecuredFreemarker.containsFreemarkerInterpolation(HttpServletRequest,
  HttpServletResponse, String)` no longer checks the URI alone when it contains `ecomseo`: a filter that serves SEO
  URIs has to call `containsFreemarkerInterpolation(HttpServletResponse, String)` with the URI, as `SeoContextFilter`
  does.
* The keyword thesaurus services, `createKeywordThesaurus`, `updateKeywordThesaurus` and `deleteKeywordThesaurus`,
  check the common permission (`COMMON_CREATE`, `COMMON_UPDATE`, `COMMON_DELETE`) instead of the catalog permission
  of the applications ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)).
* `sendMailFromTemplateSetting` no longer takes `partyIdTo` and needs `sendTo`, as looking up the email address of a
  party belongs to the applications ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)). The
  `CommonEmailShouldBeSpecified` label is removed.
* `createNote` no longer takes or returns `partyId` and no longer sets `NoteData.noteParty`, which the applications
  add to the entity ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)).
* Removed: `MfaServices.sendSecurityAlertNotification`. The framework only records the `UserAuthenticationEvent`, and
  the applications send the security alert email from an entity ECA on it
  ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)). Without the applications no alert is sent; a
  project that wants one has to add its own ECA on `UserAuthenticationEvent`.
* Removed: the old help screens that displayed help stored as content, which the link to the user manual replaced in
  22.01 ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)). The `showHelp` and `showHelpPublic`
  requests, the `showHelp` and `ShowDocument` views, `HelpScreens.xml`, `HelpLink.ftl`, the `PortletList` form, the
  `VT_HELPSTYLESHEET` theme property and the `LookupHelpDecorator`, `ShowHelp`, `showDocumentHelp` and `navigateHelp`
  common screens no longer exist: remove them from a custom theme. To link to your own documentation, set
  `userDocUri` in `general.properties`.
* Removed: the `content` and `sub-content` screen elements, which the content component now adds to the screens itself
  ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)). With them go `ModelScreenWidget.Content` and
  `SubContent`, `ContentWorkerInterface`, `DataResourceWorkerInterface`, `WidgetContentWorker`,
  `WidgetDataResourceWorker`, `ModelWidgetVisitor.visit` for `Content`, and the `renderContent...` and
  `renderSubContent...` methods of `ScreenStringRenderer` and macros of the screen macro libraries. Update the
  applications together with the framework, and remove these methods from a custom renderer or visitor.
* Moved: the `forgotPassword` request, from `common-controller.xml` to the controller of the commonext application
  component ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)), as it needs the party and product
  store data of the applications. The login pages of the themes link to it only when the webapp has the request, so
  webtools and the webapps that do not include `component://commonext/webapp/WEB-INF/controller.xml`, directly or
  through another controller, no longer offer it. A custom webapp can include that controller or define its own
  `forgotPassword` request, and a custom login template should check for the request in the same way. Removed: the
  `forgotPasswordReset` request, which no longer worked, as the reset email links to `passwordChange`, and the unused
  `GetSecurityQuestion.ftl` of the themes.
* Moved into the framework, as the framework uses them and they need nothing from the applications
  ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)): the `common-js` webapp, from the commonext
  application component to the `common` component; the `importIssuerProvision` service, from securityext to the
  `security` component, with its class renamed to `org.apache.ofbiz.security.cert.CertificateServices`; and the
  `hostedPathAlias`, `isDefault` and `displayMaintenancePage` fields of `WebSite`, from the product extension to the
  entity itself. The mount point, service name and table columns do not change. Code that calls the class directly has
  to use its new name.
* Removed: the `ListSetCompanies` request, view and screens, which listed the companies of the accounting component
  ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)). A custom theme that declares the screen in its
  `Theme.xml` has to remove it.
* Removed: the CDYNE zip code services, `cdyneReturnCityState` and `cdynePostalAddressFillInCounty`, with
  `CdyneServices`, `cdyne.properties` and their labels
  ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)). They used CDYNE's legacy address lookup API,
  which the vendor, now Esendex US, has replaced with its Postal Address Verification API. Nothing called them; the
  SECAs that would have were commented out.
* Removed: the pre-configured sets of product entities of the webtools XML data export, with the `preConfiguredSetName`
  parameter and its labels ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)). To export a set of
  entities, select them or use an entity sync.
* Removed: `UtilHtml.getVisualThemeFolderNamesToExempt`
  ([OFBIZ-13960](https://issues.apache.org/jira/browse/OFBIZ-13960)). In development mode, the widget renderer no longer
  skips the unclosed tag check and the named border for every file of a theme's folder, but only for the templates that
  a `Theme.xml` declares in its properties, such as its header, footer and navigation bar;
  `ThemeFactory.getThemeTemplateLocations` returns them. Other theme templates are now checked and bordered like any
  other.

### Themes

These apply to custom themes, to plugins and applications that add scripts, and to code that calls the JavaScript
API of the common-theme:

* One template renders the scripts and the style sheets of the `<head>`:
  `component://common-theme/template/includes/HeadResources.ftl`. The `Header.ftl` of the five themes and the lookup
  and simple layouts include it; a custom theme that copied the loops over `VT_HDR_JAVASCRIPT`, `javaScripts`,
  `styleSheets`, `VT_STYLESHEET` and the right-to-left style sheets should include it instead. A script that the theme
  and a screen both declare is loaded once. The lookup and simple pages now load the scripts of the theme like the
  other pages, so `LookupDecorator` and `SimpleDecorator` no longer declare jQuery, jQuery UI, jquery-validation,
  DOMPurify, `OfbizUtil.js` and `fieldlookup.js` themselves: a custom decorator that relied on them gets them from the
  theme.
* In `Theme.xml`, a property that appends to a list (`VT_HDR_JAVASCRIPT['add']`, `VT_STYLESHEET['add']`...) can have
  an `id`. A theme that extends another one replaces the entry by declaring the same `id` with another value, or
  removes it with an empty value. The entries of the common-theme have ids; see `themes/docs/themes.adoc`.
* The libraries that the field widgets need are loaded with the scripts of the theme instead of being fetched with
  `importLibrary` when a widget needs them: the time picker, inputmask, jeditable and select2 (with their style
  sheets) and `impersonate.css`, and the files of the language of the user for the calendar, the time picker and
  select2. A theme that does not extend the common-theme has to declare them. `importLibrary` still exists (OpenLayers
  uses it) but the widgets do not.
* A library that only some screens use is declared by the screens, not loaded by the template with `importLibrary`:
  the decorators of the catalog, human resources, content and e-commerce applications declare `jstree`, and the tree
  templates call it directly. A custom screen that includes one of these templates has to load `jstree` in a decorator
  or a page screen, because the head of the page is rendered before the body.
* The initialisation of the widgets is a registry, `OfbizUI`. `bindObservers(area)` is kept and calls
  `OfbizUI.init(area)`. An initialiser that throws no longer stops the initialisation of the other widgets, an element
  is initialised once, the HTML that something else adds to the page is initialised by `OfbizUI.observe()`, and an
  area can be initialised with the `ofbiz:content-loaded` event. A theme or a plugin replaces an initialiser with
  `OfbizUI.override(name, definition)` and adapts the widgets with `OfbizUI.options`. Code that replaced
  `setLookDescription` to add a paragraph (helveticus did) should set `OfbizUI.options.formatLookupDescription`.
* The macros of the common-theme no longer write any `<script>`: the date-range-picker (initialiser
  `date-range-picker` of `OfbizUtil.js`, options as `data-*` attributes of the field), the containers that refresh themselves
  (`auto-update`), the submit button of a form that is sent by ajax (`ajax-submit-form`) and the columns of the portal
  pages (`myportal.js` selects `td[id^='portalColumn_']`; the `SORTABLE_COLUMN_LIST` variable is now a constant) are
  initialised by `OfbizUI`. A custom theme that copied one of these macros, with its script, should use the new
  initialiser (`OfbizUI.override` to change it); the initialiser needs `moment` and `daterangepicker`, which the common-theme loads. The rule is in `themes/docs/themes.adoc`. As a side effect, the labels
  and the values of the date-range-picker reach the browser decoded (they used to show `&#x27;` for an apostrophe).
* The date and date-time fields show the date in the format of the OFBiz locale of the session, which is the `lang` of
  the page (`15/03/2024 10:30:00` in French, `03/15/2024, 10:30:00 AM` in English), and read what a user types in the
  same format, as the code that used `datejs` meant to do. `datejs` was not loaded since the move to npm, so the OFBiz
  format (`2024-03-15 10:30:00`) was shown in every language, and the `data-cultureinfo`, `data-datepickerlang`,
  `data-timepicker` and `data-timepickerlang` attributes of the fields are gone. The layout comes from `Intl`
  (`OfbizDates.js`, loaded by the theme before `OfbizUtil.js`), with the Gregorian calendar and the Latin digits; the
  language of the browser plays no part. A date that is not a real date is not posted, the field goes back to its last
  valid value. The fields still post the OFBiz format (`yyyy-MM-dd[ HH:mm:ss]`), which the server reads in the time zone
  of the user, whatever the language and the time zone of the browser; the server does not read the `datetime-local`
  format (`2024-03-15T10:30`). A custom theme that does not extend the common-theme has to load `OfbizDates.js`.
* Removed: `datejs` from the npm dependencies, `timezone-js` and its zoneinfo files (`date.timezone*.js`, `plugins/date/timezones/`, `initTimeZone()`; the
  server clock of `FindJob` uses `Intl`), the `jquery.browser` plugin (a custom code that tests `jQuery.browser` should
  test the user agent), `js-cookie`, `util/application.js` (it added the `is_webkit` class to `<html>`) and the
  `moment-with-locales-es6` dependency.
* JavaScript functions that change: `getServiceResult` is deprecated, it blocks the page; use `fetchServiceResult`,
  which returns a promise. `loadJWT` returns a promise and `sendJWT` no longer blocks. `getJSONuiLabels` and
  `showjGrowlMessage` no longer block. `getJSONuiLabel` never worked (the request it called does not exist) and is a
  deprecated stub; use `getJSONuiLabels`. `ajaxUpdateAreaPeriodic` returns the timer, and the containers with
  `auto-update-target` now refresh (they never did: the `fjTimer` plugin did not exist).
* After a login, the "last visit" message (`afterlogin.lastvisit.show`) is formatted by the server, in the locale and
  the time zone of the user, and set as `_EVENT_MESSAGE_`; it used to be a script that needed `datejs`.
* The `WidgetGallery` page of webtools (`/webtools/control/WebtoolsWidgetGallery`) shows one example of each widget; the
  front-end tests in `themes/common-theme/front-tests` run against it.

## Upgrading from 24.09 to 26.11

### Environment

* Java 25 replaces Java 17: OFBiz is compiled for Java 25 and needs a JDK 25 to build and run
  ([OFBIZ-13791](https://issues.apache.org/jira/browse/OFBIZ-13791)). Install a JDK 25 and point `JAVA_HOME` at it,
  and move your own CI, Docker images and IDE settings to it as well.
* Java compiler warnings now fail the build ([OFBIZ-13793](https://issues.apache.org/jira/browse/OFBIZ-13793)), and
  this includes the Java code of your own plugins and components. Fix the warnings, or build with
  `gradlew -PXlint:none` to turn the lint warnings and the failure off.
* Gradle 9 replaces Gradle 8. Run `gradle/init-gradle-wrapper.sh` (or `init-gradle-wrapper.ps1`) again to get the
  new wrapper.
* The asciidoctor Gradle plugins (`org.asciidoctor.jvm.convert`, `org.asciidoctor.jvm.pdf`) are removed. The
  documentation tasks keep their names and output folders but run AsciidoctorJ directly, so custom build scripts that
  declare tasks of type `AsciidoctorTask` must apply the plugin themselves
  ([OFBIZ-13721](https://issues.apache.org/jira/browse/OFBIZ-13721)).
* The embedded Tomcat moves from 9 to 11, and with it from Java EE (`javax.*`) to Jakarta EE 11 (`jakarta.*`):
  Servlet 6.1, Jersey 4 and Spring 7 ([OFBIZ-12989](https://issues.apache.org/jira/browse/OFBIZ-12989),
  [#2428](https://github.com/apache/ofbiz-framework/pull/2428)). See "Custom code" below.
* Groovy moves from 3 to 6, and its Maven group from `org.codehaus.groovy` to `org.apache.groovy`
  ([#2417](https://github.com/apache/ofbiz-framework/pull/2417)).
* Derby support is removed and H2 is the default embedded database
  ([#1221](https://github.com/apache/ofbiz-framework/pull/1221)). If you ran OFBiz on Derby, export your data with
  the entity export tools on 24.09 and import it into H2 or an external database after the upgrade.
* The ical4j dependency and the extra `packages.atlassian.com` Maven repository are removed
  ([OFBIZ-13816](https://issues.apache.org/jira/browse/OFBIZ-13816)).

### Configuration

* `entityengine.xml`: the `localderby*` datasources and the `derby` field type are removed; use the `localh2*`
  datasources instead. `fieldtypederby.xml`, `runtime/data/derby.properties` and the `jdbc-password.derby-*` keys are
  gone ([#1221](https://github.com/apache/ofbiz-framework/pull/1221)).
* `web.xml` of custom webapps: switch to the Jakarta EE namespace and schema, and remove the
  `org.apache.ofbiz.webapp.control.CacheFilter` filter, which no longer exists
  ([#2482](https://github.com/apache/ofbiz-framework/pull/2482)).
* `log4j2.xml`: the `OFBizDynamicThresholdFilter` and the `packages="org.apache.ofbiz.base.log4j"` attribute are
  removed; a custom `log4j2.xml` that still uses them fails to load
  ([#2426](https://github.com/apache/ofbiz-framework/pull/2426)).
* `controller.xml`: the `http` view handler ([#2210](https://github.com/apache/ofbiz-framework/pull/2210)) and the
  `screenxls` view handler ([#1973](https://github.com/apache/ofbiz-framework/pull/1973)) are removed. Use `screenxlsx`
  for spreadsheets.
* Screen, form, grid, menu and tree locations must be `component://` locations. To load them from a plain file path,
  set `allowFilePaths` in `security.properties`
  ([#1650](https://github.com/apache/ofbiz-framework/pull/1650)). The same applies to the survey template of a
  product store survey (`ProductStoreSurveyAppl.surveyTemplate`): change a plain file path such as
  `/applications/content/template/survey/GenericSurvey.ftl` to `component://content/template/survey/GenericSurvey.ftl`
  ([#2688](https://github.com/apache/ofbiz-framework/pull/2688)).
* REST: services marked `export="true"` are no longer published as REST endpoints. Declare the endpoints you need in a
  `*.rest.xml` file in your component's `api` directory, as described in the rest-api component documentation
  ([#1609](https://github.com/apache/ofbiz-framework/pull/1609)). The rest-api component now lives in
  `framework/rest-api`, so remove `plugins/rest-api` from your checkout
  ([#1357](https://github.com/apache/ofbiz-framework/pull/1357)).
* Service definitions: the `action` attribute of `<service>` is removed from `services.xsd`
  ([#1354](https://github.com/apache/ofbiz-framework/pull/1354)).
* `serviceengine.xml`: the `clojure` engine is removed
  ([OFBIZ-13798](https://issues.apache.org/jira/browse/OFBIZ-13798)). Services declared with `engine="clojure"` no
  longer load; port them to Groovy or Java, or keep `StandardClojureEngine` from release24.09 in your own plugin
  with the `org.clojure:clojure` dependency and an `<engine>` entry.
* The `datafile` component and the Webtools Data File tools (`viewdatafile`) are removed, with `datafiles.xsd` and
  the `ModelDataFile` cache setting ([OFBIZ-13815](https://issues.apache.org/jira/browse/OFBIZ-13815)).
  Convert `<data-file>` imports to entity XML or a custom service, or keep the component from release24.09 as a
  plugin.
* SOAP is removed ([OFBIZ-13821](https://issues.apache.org/jira/browse/OFBIZ-13821)); it had been disabled since
  [OFBIZ-12212](https://issues.apache.org/jira/browse/OFBIZ-12212). The `soap` event handler and service engine, the
  `main-soap` service location, the webtools `SOAPService` request and WSDL view, `framework/service/config/axis2` and
  the `secureSoapAnswer` property are gone, and `SOAPService` is removed from `http.request-map.list` in
  `url.properties`. The `<namespace>` element of `<service>` is removed from `services.xsd`; delete it from your
  service definitions. Expose services through a `*.rest.xml` file of the rest-api component instead.
* RMI is removed ([OFBIZ-13821](https://issues.apache.org/jira/browse/OFBIZ-13821)); it had been disabled since
  [OFBIZ-6942](https://issues.apache.org/jira/browse/OFBIZ-6942). The `rmi` service engine, the `main-rmi` and
  `rita-rmi` service locations, the `rmi` start loader with its `rmi-dispatcher` and `naming-container` containers,
  `rmi.properties`, the RMI keystores (`ofbizrmi.jks`, `ofbizrmi-truststore.jks`, `rmitrust.jks`), the
  `ofbiz.rmi.keyStore*` properties of `jsse.properties` and `remotedispatcher.exportall` are gone. Remove `rmi` from
  the `loaders` of your own containers and from any `-Dofbiz.start.loaders` value; services declared with
  `engine="rmi"` no longer run. Use the REST API for remote access to services.
* Entity definitions: `encrypt="salt"` is removed; use `encrypt="true"`, which now gives the same randomized
  encryption ([#2055](https://github.com/apache/ofbiz-framework/pull/2055)).
* Widgets: `<if-entity-permission>` is removed from `widget-common.xsd`
  ([#1235](https://github.com/apache/ofbiz-framework/pull/1235)).
* Widgets: multi forms render at most `widget.form.multi.maxViewSize` rows per page (`widget.properties`, 200 by
  default), whatever view size the request or the screen asks for. Raise it, or override it with a `SystemProperty`
  record, if a custom multi form must show more rows on one page
  ([OFBIZ-13863](https://issues.apache.org/jira/browse/OFBIZ-13863)).
* Tests: `<groovy-test-suite>` is removed from `test-suite.xsd` (commit 5a67b40971), and the `createTestReports`
  Gradle task is replaced by `createTestReport` and `createFramedTestReport`
  ([#1603](https://github.com/apache/ofbiz-framework/pull/1603)).
* Tests: `<simple-method-test>` is removed from `test-suite.xsd`, with the `SimpleMethodTest` class. It always ran the
  simple-method in service mode; call `SimpleMethod.runSimpleService` from a `<jupiter-test-suite>` class instead, or
  `SimpleMethod.runSimpleEvent` with mock request and response objects to test a simple-method used as an event.
  `spring-test` and `spring-web` are now test-only dependencies, so custom main code that uses them must declare them
  in its own `build.gradle` ([OFBIZ-13843](https://issues.apache.org/jira/browse/OFBIZ-13843)).
* Tests: `<webdriver-test>` is removed from `test-suite.xsd`. It loaded an `org.apache.ofbiz.testtools.WebDriverTest`
  class that OFBiz never shipped; a project that provided its own has to move those tests to a `<jupiter-test-suite>`
  class ([OFBIZ-13875](https://issues.apache.org/jira/browse/OFBIZ-13875)).
* Security: the login services check `SECURITY_CREATE` and `SECURITY_PWD_UPDATE` instead of `PARTYMGR_CREATE` and
  `PARTYMGR_UPDATE` to create a user login for another party or change another user's password. Grant the new
  permissions to the security groups that need them
  ([#1276](https://github.com/apache/ofbiz-framework/pull/1276)).
* Webtools: the JSP entity tools are removed: the `ModelWriter` and `ModelGroupWriter` requests and the
  `tablesMySql`, `dataMySql`, `droptablesMySql`, `droptablesplain`, `ModelWriter` and `ModelGroupWriter` views
  ([OFBIZ-13817](https://issues.apache.org/jira/browse/OFBIZ-13817)). Use "Induce Model XML from Database", the entity
  reference and the SQL processor instead.
* Webtools: the `TestService`, `streamTest`, `yahoo` and `chain` sample requests are removed, as are the
  `serviceStreamTest` test service and the `serviceStreamInterface` service interface
  ([OFBIZ-13817](https://issues.apache.org/jira/browse/OFBIZ-13817)).
* EntitySync no longer synchronizes data ([OFBIZ-13820](https://issues.apache.org/jira/browse/OFBIZ-13820)):
  the remote push and pull and the offline export and import are removed, with the `runEntitySync`,
  `runPullEntitySync`, `pullAndReportEntitySyncData`, `storeEntitySyncData`, `remote*EntitySyncData*`,
  `runOfflineEntitySync`, `loadOfflineEntitySyncData`, `updateOfflineEntitySync` and `resetEntitySyncStatus`
  services, the `entity-sync-rmi` service location and the Webtools Entity Sync Status page. The EntitySync records
  stay and can still select the entities to export in the Webtools XML Data Export page; to move data between
  instances, use the XML export and import.
* The `sendTelecomMessage` service and the `sendTelecomMessageInterface` service interface are removed, with
  `TelecomServices`, the `telecom.notifications.enabled` and `telecom.notifications.redirectTo` properties and the
  `defaultFromTelecomAddress` property of `general.properties`
  ([OFBIZ-13848](https://issues.apache.org/jira/browse/OFBIZ-13848)). Nothing calls the service or implements the
  interface. The telecom entities and their seed types stay; call your gateway service directly and record the
  message with `createCommunicationEvent`.
* `framework/base/config/cache.properties` is removed. Cache settings are declared with `<cache>` elements in the
  `ofbiz-component.xml` of the component that owns the cache, for example
  `<cache name="widget.screen.locationResource" expire-time="10000"/>` or
  `<cache name-prefix="entitycache." max-size="5000"/>`. To change a setting for your installation, declare the same
  name or prefix in your own component with only the attributes you want to change. Declarations are merged attribute
  by attribute: for each attribute an exact name beats a prefix, a longer prefix beats a shorter one, and between
  declarations of the same name or prefix the component loaded last wins. `<cache>` elements must come after every
  other element of `ofbiz-component.xml`.
  The keys map as follows: `maxSize`/`maxInMemory` to `max-size`, `expireTime` to `expire-time`, `useSoftReference`
  to `soft-values`. The `default.*` and `${entity-name}`-style keys have no replacement; use `name-prefix` instead
  ([OFBIZ-13833](https://issues.apache.org/jira/browse/OFBIZ-13833)).
* Servers sharing a database can clear each other's caches through a cache invalidation bus
  ([OFBIZ-13881](https://issues.apache.org/jira/browse/OFBIZ-13881)). A provider plugin installs the bus; the framework
  ships none, so a single server is unchanged. Entity changes are published after commit, as primary key values only,
  by `org.apache.ofbiz.entity.cache.EntityCacheInvalidator`: select it on a delegator with
  `distributed-cache-clear-enabled="true"` and
  `distributed-cache-clear-class-name="org.apache.ofbiz.entity.cache.EntityCacheInvalidator"`. The deprecated JMS
  implementation stays the default until it is removed (see the next entry). Entity caches are distributed by
  `EntityCacheInvalidator` whatever their `<cache>` policy. Other caches are local by default: declare
  `policy="invalidate"` in the `<cache>` element of a cache holding data read from the database (the framework and
  applications do so for `security.AuthorizationCache` and `product.config`), so its
  removals and clears are applied on the other servers. Only removals and clears are distributed, so this helps a cache
  only if code removes or clears it when its data changes. The `*.content.rendered` caches stay local for that reason:
  nothing removes their entries when the content changes. A cache created a second time under the same name, which
  gets an index suffix, stays local too, since the suffix can differ between servers. With a bus installed, OFBiz logs
  a warning for each cache without a `<cache>` declaration, so new caches state their policy. Removals from distributed
  caches are published at once, not after a surrounding transaction commits. The bus must be authenticated: a forged
  message can clear any distributed cache. Remote entity invalidation is coarser than the JMS path: each row changed on
  another server clears the entity's list and object caches (and those of the view entities containing it), not only
  the condition caches the row matches. A find running inside an older `REPEATABLE READ` snapshot can still read and
  cache a row older than an invalidation that already arrived.
* The JMS service engine is deprecated and will be removed after this release
  ([OFBIZ-13912](https://issues.apache.org/jira/browse/OFBIZ-13912), removal in
  [OFBIZ-13829](https://issues.apache.org/jira/browse/OFBIZ-13829)). Its only use in OFBiz is the default distributed
  entity cache clearing, `org.apache.ofbiz.entityext.cache.EntityCacheServices` with the `distributedClear*` services,
  which goes with it. To keep clearing the caches of servers that share a database, select
  `org.apache.ofbiz.entity.cache.EntityCacheInvalidator` as `distributed-cache-clear-class-name` on the delegator and
  install a plugin that provides the cache invalidation bus. Services with `engine="jms"`, the `<jms-service>`
  configuration of `serviceengine.xml`, `enableJMS` in `service.properties` and
  `LocalDispatcher.getJMSListenerFactory()` are removed along with it. OFBiz logs a warning at start-up when a delegator
  clears caches through JMS, when a JMS listener is configured, and when a service first runs on the JMS engine.
* The HTTP engine example for distributed entity cache clearing is removed: the `localhostClear*` services, the
  `distributedClear*` service groups of `entityext/servicedef/groups.xml` and the commented `group` variants of the
  `distributedClear*` services. The `http` engine they relied on no longer exists; the `distributedClear*` services keep
  their `jms` definitions ([OFBIZ-13905](https://issues.apache.org/jira/browse/OFBIZ-13905)).

### Custom code

* Jakarta EE: replace `javax.servlet`, `javax.el`, `javax.mail`, `javax.transaction`, `javax.ws.rs` and
  `javax.inject` with their `jakarta.*` packages ([OFBIZ-12989](https://issues.apache.org/jira/browse/OFBIZ-12989),
  [#1527](https://github.com/apache/ofbiz-framework/pull/1527),
  [#2413](https://github.com/apache/ofbiz-framework/pull/2413)). Tools such as OpenRewrite or the Eclipse
  Transformer can do most of this. The `request` attribute of the `userLogin` service is now a
  `jakarta.servlet.http.HttpServletRequest`.
* Entity engine:
  * `Delegator` gains `createAllByBatchProcess`, and `GenericHelper` gains `createAll`
    ([#857](https://github.com/apache/ofbiz-framework/pull/857)); custom implementations must add them.
  * `EntityQuery.use` takes a `DelegatorProvider`; recompile code that calls it
    ([#923](https://github.com/apache/ofbiz-framework/pull/923)).
  * `GenericDelegator` does its start-up work in `initialize()`; a custom `DelegatorFactory` must call it
    ([#2537](https://github.com/apache/ofbiz-framework/pull/2537)).
  * `ModelEntity` and `ModelViewEntity` lose most public constructors; use
    `ModelEntity.createFromDatabaseMetaData` ([#2536](https://github.com/apache/ofbiz-framework/pull/2536)).
  * Condition lists and field maps are immutable, `EntityUtil.makeFields` takes `Object...`, and the varargs
    `EntityFieldMap` constructor is removed ([#2462](https://github.com/apache/ofbiz-framework/pull/2462)).
  * `EntityDataLoader.loadData` returns `long` ([#1460](https://github.com/apache/ofbiz-framework/pull/1460)).
* Service engine:
  * `LocalDispatcher` gains `runAsyncTracked` ([#904](https://github.com/apache/ofbiz-framework/pull/904)) and
    `initDispatchContext` (commit b3ff76a0a8, [OFBIZ-13153](https://issues.apache.org/jira/browse/OFBIZ-13153)).
  * `ModelService` validation methods take a `LocalDispatcher`
    ([#869](https://github.com/apache/ofbiz-framework/pull/869)), and `getAction`/`setAction` are removed
    ([#1354](https://github.com/apache/ofbiz-framework/pull/1354)).
  * `ServiceUtil.getPartyIdCheckSecurity` is removed ([#1260](https://github.com/apache/ofbiz-framework/pull/1260)).
  * In Groovy services, `makeValue` returns a `GenericValue`, and `success` and `error` return a `Map`
    ([#2096](https://github.com/apache/ofbiz-framework/pull/2096)).
  * The SOAP classes are removed: `SOAPEventHandler`, `SOAPClientEngine` and `SoapSerializer`, together with
    `ModelService.toWSDL`, `getWSDL`, `getTypes`, `getNameSpace`, `setNameSpace`, `TNS` and `XSD`,
    `ModelParam.getWSDLPart` and `DispatchContext.getWSDL`
    ([OFBIZ-13821](https://issues.apache.org/jira/browse/OFBIZ-13821)). The axis2, wsdl4j, `javax.xml.soap-api` and
    `geronimo-jaxrpc_1.1_spec` libraries are no longer on the classpath.
  * The RMI classes are removed: the `org.apache.ofbiz.service.rmi` package (`RemoteDispatcher` and its
    implementation, `RmiServiceContainer`, `RmiServiceEngine`, the SSL socket factories and `ExampleRemoteClient`),
    `NamingServiceContainer` and `RMIExtendedSocketFactory`
    ([OFBIZ-13821](https://issues.apache.org/jira/browse/OFBIZ-13821)).
* Security:
  * A custom `Security` implementation is registered through the new `SecurityProvider` SPI instead of
    `Security.setDelegator` ([#2477](https://github.com/apache/ofbiz-framework/pull/2477)).
  * `SSLUtil` takes a trust `KeyStore` instead of a boolean, and the accept-any-certificate options of `SSLUtil`,
    `HttpClient` and `URLConnector` are removed ([#2190](https://github.com/apache/ofbiz-framework/pull/2190)).
  * `DesCrypt` and the legacy `EntityCrypto` and `HashCrypt` formats are removed
    ([#2167](https://github.com/apache/ofbiz-framework/pull/2167)). See "Data" below.
  * `JWTManager.validateToken` takes a `Delegator`, and `getJWTKey` is removed
    ([#918](https://github.com/apache/ofbiz-framework/pull/918)).
  * `UtilCodec.encodeUrl(String, Map)` and `SecuredUpload.isValidText(String, List, boolean)` are removed
    ([#2367](https://github.com/apache/ofbiz-framework/pull/2367)).
* Widgets and rendering:
  * Several model classes are final or have restricted constructors: forms
    ([#2485](https://github.com/apache/ofbiz-framework/pull/2485),
    [#2483](https://github.com/apache/ofbiz-framework/pull/2483)), screens, menus, trees and themes
    ([#2493](https://github.com/apache/ofbiz-framework/pull/2493)). Extend them through the widget XML instead.
  * The visitors and renderers gain abstract methods for the date range picker
    ([#879](https://github.com/apache/ofbiz-framework/pull/879)) and verbatim FreeMarker
    ([#2334](https://github.com/apache/ofbiz-framework/pull/2334)), and the FreeMarker rendering methods take a
    `Locale` ([#933](https://github.com/apache/ofbiz-framework/pull/933)).
  * The macro renderers no longer compile strings as templates
    ([#2334](https://github.com/apache/ofbiz-framework/pull/2334),
    [#2330](https://github.com/apache/ofbiz-framework/pull/2330)).
  * The HTML menu and tree renderers are removed; use the macro renderers
    ([#2478](https://github.com/apache/ofbiz-framework/pull/2478)).
  * The `MinimalActions` screen of common no longer sets the `isEcommercePresent` field
    ([OFBIZ-13867](https://issues.apache.org/jira/browse/OFBIZ-13867)).
  * `LookupField.getTargetParameterList` is removed ([#2461](https://github.com/apache/ofbiz-framework/pull/2461)).
  * `UelFunctions.getFunctionMapper` returns `UelFunctions.Functions`, which is final, and `setFunction` is removed
    (commit c7f1ea4d18, [OFBIZ-13372](https://issues.apache.org/jira/browse/OFBIZ-13372)).
  * The `multi-block` attribute of `html-template` is deprecated and has no effect: inline scripts are rendered where
    they appear in the template instead of being served through the `getJs` request at the end of the body. Remove
    the attribute from custom screens, and wrap in a document-ready handler any script that relied on running after
    the rest of the page. `ScriptLinkHelper`, `CommonEvents.jsResponseFromRequest`,
    `HtmlWidget.HtmlTemplate.isMultiBlock` and the `getJs` and `js` requests of the common controller are removed
    ([OFBIZ-13831](https://issues.apache.org/jira/browse/OFBIZ-13831)). A deployment that enforces a
    Content-Security-Policy without `'unsafe-inline'` will block these scripts.
* REST: `OpenApiUtil`, `OFBizApiConfig`, the REST `Error` response and the authentication and OpenAPI resources
  changed signatures, and the classes behind `export="true"` endpoints are removed
  ([#1568](https://github.com/apache/ofbiz-framework/pull/1568),
  [#1575](https://github.com/apache/ofbiz-framework/pull/1575),
  [#1609](https://github.com/apache/ofbiz-framework/pull/1609),
  [#1675](https://github.com/apache/ofbiz-framework/pull/1675),
  [#1790](https://github.com/apache/ofbiz-framework/pull/1790),
  [#2474](https://github.com/apache/ofbiz-framework/pull/2474)).
* Other framework classes:
  * `EntitySyncContext` and all `EntitySyncServices` methods except `cleanSyncRemoveInfo`; the entity names of an
    EntitySync are available from `EntityGroupUtil.getEntityNamesByEntitySync`
    ([OFBIZ-13820](https://issues.apache.org/jira/browse/OFBIZ-13820)).
  * minilang simple-map operations ([#2499](https://github.com/apache/ofbiz-framework/pull/2499)).
  * `ArtifactInfoFactory` ([#2504](https://github.com/apache/ofbiz-framework/pull/2504)).
  * `JmsListenerFactory` ([#2517](https://github.com/apache/ofbiz-framework/pull/2517)).
  * the temporal expressions ([#2518](https://github.com/apache/ofbiz-framework/pull/2518)).
  * `FlexibleServletAccessor` and `ConfigXMLReader`
    ([#2498](https://github.com/apache/ofbiz-framework/pull/2498)).
  * the null entity sentinels ([#2535](https://github.com/apache/ofbiz-framework/pull/2535)).
  * `OfbizUrlBuilder` ([#841](https://github.com/apache/ofbiz-framework/pull/841)).
  * `UtilHttp.getMultiPartParameterMap` ([#2429](https://github.com/apache/ofbiz-framework/pull/2429)).
  * `FindServices.createConditionList` ([#860](https://github.com/apache/ofbiz-framework/pull/860)).
  * the JUnit suite wrapper ([#1648](https://github.com/apache/ofbiz-framework/pull/1648)).
  * the image classes, now on jdom2 ([#819](https://github.com/apache/ofbiz-framework/pull/819)).
  * the unused members removed by [#2482](https://github.com/apache/ofbiz-framework/pull/2482).
  * the `org.apache.ofbiz.datafile` package ([OFBIZ-13815](https://issues.apache.org/jira/browse/OFBIZ-13815)).
  * the `org.apache.ofbiz.webapp.webdav` package, with the `requestHandlerFactoryClass` servlet parameter it read
    ([OFBIZ-13816](https://issues.apache.org/jira/browse/OFBIZ-13816)).
  * the EOModel export: `UtilPlist`, `ModelEntity.writeEoModelText` and `createEoModelMap`, the `createEoModelMap`
    and `writeServiceCallGraphEoModel` methods of the webtools artifact info classes,
    `ServiceEcaAction.getShortDisplayDescription`, and the `exportEntityEoModelBundle` and
    `exportServiceEoModelBundle` services and their webtools pages
    ([OFBIZ-13817](https://issues.apache.org/jira/browse/OFBIZ-13817)).
* Applications no longer reference the projectmgr plugin
  ([OFBIZ-13854](https://issues.apache.org/jira/browse/OFBIZ-13854)). The `projectAssoOrder` order screen, the
  project request form of the party communication event screens (`form=request`), the `projectMgrExists` context
  field and the sfa `updateTaskAssigment` request are removed. projectmgr lists a project's orders and creates
  requests from communication events on its own screens.
* `UtilCache` runs on Caffeine through a small cache SPI (`CacheProvider`, `CacheStore`) and its API is tidied
  ([OFBIZ-13833](https://issues.apache.org/jira/browse/OFBIZ-13833)): `getCacheLineKeys()` becomes `keys()`,
  `erase()` becomes `clear()`, `getMaxInMemory()`, `setMaxInMemory()`, `getSizeLimit()` and `setSizeLimit()` become
  `getMaxSize()` and `setMaxSize()` (now `long`), and `getCacheLineTable()`, `getCacheLineValues()`,
  `getMissCountNotFound()`, `CacheLine` and its subclasses are removed. The trailing `String... names` parameters of
  `createUtilCache` and `getOrCreateUtilCache` are removed, and so are `getCacheNamePrefixes()` and
  `getCacheNames(String)` of the entity `AbstractCache`. `UtilCache` is no longer `Serializable`. New:
  `get(key, loader)`, which loads and caches the value on a miss, and
  `setSettings(maxSize, expireTime, useSoftReference)`, which changes several settings with a single rebuild.
  `CacheSoftReference`, `ReferenceCleaner`, `ExecutionPool.Pulse`, `ExecutionPool.ExecutionPoolPulseWorker`,
  `addPulse`, `removePulse` and `UtilCache.onEviction` are removed. Size eviction now uses Caffeine's frequency-based
  policy rather than LRU, which only matters for caches given a max-size.
* The forms of `component://content/widget/cms/CMSForms.xml` that no screen renders are removed: `EditContent`,
  `UpdateContentPurposeOperation`, `AddContentPurposeOperation`, `EditAddContentMaster`, `EditAddContent`,
  `EditAddBioContent`, `AddResponse`, `EditAddImageMaster`, `EditAddImage` and `EditAddBioImage`, with the
  `ContentTemplateImageCentered`, `ContentTemplateImageLeft` and `ContentTemplateTextOnly` labels
  ([OFBIZ-13883](https://issues.apache.org/jira/browse/OFBIZ-13883)).
* The content `persistContent` and `persistImage` requests, which only those forms used, are removed with the
  `uploadContentAndImage` and `uploadContentStuff` events of `UploadContentAndImage`. Call the `persistContentAndAssoc`,
  `createContentFromUploadedFile` or `createBlogEntry` services instead
  ([OFBIZ-13898](https://issues.apache.org/jira/browse/OFBIZ-13898)).
* `UtilCache.get(key, loader)` now runs the loader outside any lock, may run it more than once at a time for the same
  key, and caches the result only if no invalidation for that cache arrived from another server during the load
  ([OFBIZ-13881](https://issues.apache.org/jira/browse/OFBIZ-13881)). `getOrCreateUtilCache` has an overload with a
  `publishRemovals` argument for caches whose owner tells the other servers about changes itself. A provider plugin
  implements `org.apache.ofbiz.base.util.cache.InvalidationBus` and installs it with `CacheInvalidation.install`.

### Themes

These apply to custom themes and to themes that override the common-theme macro libraries:

* `renderTextField` gains `type`, `pattern`, `required`, `step`, `min` and `max` parameters, and `renderAsterisks`
  drops `requiredStyle` ([#862](https://github.com/apache/ofbiz-framework/pull/862),
  [#965](https://github.com/apache/ofbiz-framework/pull/965)).
* `renderScreenletBegin` gains a `screenHeader` parameter ([#1342](https://github.com/apache/ofbiz-framework/pull/1342)).
* The theme header no longer gets `person` and `partyGroup`, and `defaultOrganizationPartyGroupName` is renamed
  `defaultOrganizationName` ([#1270](https://github.com/apache/ofbiz-framework/pull/1270)).
* JavaScript libraries come from npm, so the `/common/js/jquery/...` paths are gone
  ([#1146](https://github.com/apache/ofbiz-framework/pull/1146)), as are the `moment-timezone` files
  ([#879](https://github.com/apache/ofbiz-framework/pull/879)). jQuery moves from 3 to 4, which removes deprecated
  jQuery APIs.
* The `<@scriptTagsFooter/>` directive is deprecated and renders nothing; delete it from the footer template of a
  custom theme
  ([OFBIZ-13831](https://issues.apache.org/jira/browse/OFBIZ-13831)).
* The `ServiceNotification` email screen moves to `component://common/widget/EmailScreens.xml`
  ([#1398](https://github.com/apache/ofbiz-framework/pull/1398)).

### Data

* Encrypted fields: values written with the older cipher configuration still decrypt, but run the `reencryptFields`
  service after the upgrade to rewrite them with the current one
  ([#2055](https://github.com/apache/ofbiz-framework/pull/2055); see "Entity field encryption" in the security
  documentation).
* `EntityCrypto` no longer reads values and keys in the salted-base64 and legacy hash formats that came before its
  Shiro-based handler, nor keys encrypted with `DesCrypt`
  ([#2167](https://github.com/apache/ofbiz-framework/pull/2167)). If your database was created by an old OFBiz
  release, make sure it holds none of these before you upgrade.
* New framework entities, created automatically at start-up: `JobTracker`, `TrackedJobResult` and their views,
  `MailSmtpConfig`, `MailDkimConfig`, `SecretAuditLog` and `ShortenedPath`.
* The OLAP/BI entity group (`EntityGroup` 6800) is removed from the seed data
  ([#2479](https://github.com/apache/ofbiz-framework/pull/2479)).
* `DATAFILE_MAINT` is no longer seeded; existing permission rows for it are harmless and can be deleted
  ([OFBIZ-13815](https://issues.apache.org/jira/browse/OFBIZ-13815)).
* EntitySync: the run status, history and remote target fields (`runStatusId`, `targetServiceName`,
  `targetDelegatorName`, `forPullOnly`, `forPushOnly` and the `EntitySyncHistory` records) are no longer written.
  Delete any `JobSandbox` record that runs `runEntitySync` or `runPullEntitySync`. Job 8200 (`cleanSyncRemoveInfo`)
  stays ([OFBIZ-13820](https://issues.apache.org/jira/browse/OFBIZ-13820)).
* Changing a portal page that the user does not own, or its columns and portlets, now needs `PORTALPAGE_ADMIN`, the
  permission the portal page screens already check, instead of `MYPORTALBASE_ADMIN`. Grant `PORTALPAGE_ADMIN` to any
  security group that relied on the old permission ([OFBIZ-13825](https://issues.apache.org/jira/browse/OFBIZ-13825)).
* Data resources no longer render a FreeMarker template stored as `ELECTRONIC_TEXT`. The content seed data resources
  `CONTENT_ERROR_403`, `CONTENT_ERROR_404`, `CONTENT_ERROR_404_FR`, `CONTENT_ERROR_410`, `STDWRAP001`,
  `TEMPLATE_IMAGE_LEFT` and `TEMPLATE_TEXT_ONLY` now read theirs from files in `applications/content/template`.
  The unused `WRAP_ARTICLE`, `WRAP_NEXT_PREV`, `WRAP_VIEW`, `WRAP_STD_LOOP`, `LEFTBAR`, `TMPLT_IMG_CENTER`,
  `WRAP_ARTICLE_TABLE`, `WRAP_STD_001`, `IMAGE_CENTERED`, `IMAGE_LEFT`, `TEMPLATE_TEXT` and `TMPLT_IMG_CENTER_FL`
  are no longer in the content seed data. Reload the seed data, and move any custom FreeMarker template stored as
  `ELECTRONIC_TEXT` to a file ([OFBIZ-13878](https://issues.apache.org/jira/browse/OFBIZ-13878)).
