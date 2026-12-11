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

# Apache OFBiz®

[![Licence](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](http://www.apache.org/licenses/LICENSE-2.0)
[![Version](https://img.shields.io/badge/Version-trunk-red.svg)](https://github.com/apache/ofbiz-framework)

[![Java CI with Gradle](https://github.com/apache/ofbiz-framework/actions/workflows/gradle.yml/badge.svg?branch=trunk)](https://github.com/apache/ofbiz-framework/actions/workflows/gradle.yml)
[![CodeQL](https://github.com/apache/ofbiz-framework/actions/workflows/codeql-analysis.yml/badge.svg)](https://github.com/apache/ofbiz-framework/actions/workflows/codeql-analysis.yml)<!-- For the CodeQL badge to not get stuck on failing, you need to delete the last failing CodeQL workflow (AKA action)-->
[![Build Status](https://ci2.apache.org/badges/ofbizTrunkFrameworkPlugins.svg)](https://ci2.apache.org/#/builders?tags=%2BofbizTrunkFrameworkPlugins)<!--For the BuildBot badge to not get stuck on failure, ALL builds of all branches handled by https://github.com/apache/infrastructure-bb2/blob/master/ofbiz.py need to pass-->
[![services health](https://qpkb254zxeu.montastic.io/badge)](https://qpkb254zxeu.montastic.io)

[![Scorecard supply-chain security](https://github.com/apache/ofbiz-framework/actions/workflows/scorecard.yml/badge.svg)](https://github.com/apache/ofbiz-framework/actions/workflows/scorecard.yml)
[![openssf scorecard](https://api.securityscorecards.dev/projects/github.com/apache/ofbiz-framework/badge)](https://securityscorecards.dev/viewer/?uri=github.com/apache/ofbiz-framework)
[![openssf best practices](https://www.bestpractices.dev/projects/8708/badge)](https://www.bestpractices.dev/projects/8708)

---

Welcome to **Apache OFBiz**! A powerful top level Apache software project. OFBiz
is an Enterprise Resource Planning (ERP) System written in Java and houses a
large set of libraries, entities, services and features to run all aspects of
your business.

For more details about OFBiz please visit the OFBiz Documentation page:

[OFBiz documentation](http://ofbiz.apache.org/documentation.html)

[OFBiz License](http://www.apache.org/licenses/LICENSE-2.0)

## Notes

> **Note** -
> If you want to use Eclipse, read the [Setup eclipse project for OFBiz](#setup-eclipse-project-for-ofbiz)
> section to set it up.

> **Note** -
> If you want to use an external database like MySQL or PostgreSQL, read
> the [Setup an external database](#setup-an-external-database-like-mysql-postgresql-etc) section.

> **Note** -
> If you want to run OFBiz without an internet connection, read the
> [Running gradle tasks without an internet connection](#running-gradle-tasks-without-an-internet-connection) section.

> **Note** -
> The directory structure and repositories have changed. For more
> information read the [Repository and directory structure](#repository-and-directory-structure) section.

> **Note** -
> If you are in China you may encounter network issues or proxy settings. This is unrelated to OFBiz.

> **Note** -
> If you are upgrading from an earlier release, read [UPGRADING.md](UPGRADING.md) and
> [applications/UPGRADING.md](applications/UPGRADING.md).


## System requirements

The only requirements to run OFBiz are

* to have the Java Development Kit (JDK) version 25 installed on your system
(not just the JRE, but the full JDK) that you can download from the link below.
Make sure to set the `$JAVA_HOME` environment variable.
[JDK download](https://adoptium.net/).
[To know more about the JDK](https://medium.com/@javachampions/java-is-still-free-2-0-0-6b9aa8d6d244)

> **Warning** -
> On Windows, do not install OFBiz in a directory whose path contains spaces.

* If on Windows, a Powershell version >= 7.1.3 installed that you can download from the below link.
[Powershell](https://github.com/PowerShell/PowerShell)

## Configuration system
A new configuration system has been implemented.
If you want to set up another database than H2 (Highly recommended for anything else than sandbox usage),  
you can do it easily by creating a .conf file.
You can find examples in `framework/entity/config/samples`.
Define a delegator and a datasource, and you're all set.

Please note the following rules: 
- The config files follow the [Hocon Syntax](https://learnxinyminutes.com/hocon/), a Json superset, and uses TypeSafe  
  implementation by default. Hocon is able to use environment variables.
- You can disable this behavior by setting 'ofbiz.config.overload.enable' in `start.properties` to false.
  - This will allow you to use the vanilla Xml-only config system.
- **All files** with .conf extension and located in the `config` folder of a plugin or framework component will be read.
- You can pass files names as launching parameters with `-c` argument.
  - Example for local developement : `./gradlew ofbiz --args="-c file=/tmp/myfile.conf"`
  - Example for binary args (prod) : `ofbiz -c file=myfile.conf`'
  - Warning : Files loaded in this way will be prioritized over files that are not specified.
  - This means that if `myfile.conf` (passed as startup parameter) and `myOtherFile.conf` (in a plugin) both define a `foo` parameters,   
  it is the value in `myfile.conf` that will be used.
- For now, you can use this system to override entitygine.xml configs, and serviceengine.xml configs.

<!-- tag: quickstart -->
## Quick start

To quickly install and fire-up OFBiz, please follow the below instructions from
the command line at the OFBiz top level directory (folder).

### Download the Gradle wrapper

MS Windows: `init-gradle-wrapper`

> **Important**
>
> - If you encounter an error
>>  "Powershell is not recognized as an internal or external command, operable program or batch file"
>
> follow the advice at: [https://s.apache.org/vdcv8](https://s.apache.org/vdcv8). If you want more details see: https://s.apache.org/urnju
>
> - If you run into problems, check the execution policy of PowerShell. See [https://s.apache.org/urnju](https://s.apache.org/urnju) for details.
> By setting the execution policy to "unrestricted", you'll be prompted to run the script once you run the init-gradle-wrapper command.

> **Note** -
> If you wonder where are stored the PowerShell Executables, here are the answers: [https://s.apache.org/w5dye](https://s.apache.org/w5dye)

Unix-like OS: `./gradle/init-gradle-wrapper.sh`

### Load all applications

OFBiz business applications (accounting, party, order, etc.) live in the
[ofbiz-applications](https://github.com/apache/ofbiz-applications) repository.
Load them before building or running OFBiz.

> **Caution** -
> This task deletes the /applications directory and replaces it with the official applications.

> **Important** -
> You need to use the last Git version, at least a 2.26 version

MS Windows: `pullAllApplicationsSource`

Unix-like OS: `./pullAllApplicationsSource.sh`

### Prepare OFBiz

#### Clean system and load the complete OFBiz data

> **Note** -
> Depending on your Internet connection speed it might take a long time
> for this step to complete if you are using OFBiz for the first time as it needs
> to download all dependencies. So please be patient!

MS Windows: `gradlew cleanAll loadAll`

Unix-like OS: `./gradlew cleanAll loadAll`

> **Warning** - This command deletes all previous data and resets it to the initial demo data.

### Start OFBiz

MS Windows: `gradlew ofbiz`

Unix-like OS: `./gradlew ofbiz`

> **Note** -
> Ignore the % progress indicator because this task does not end as long
> as OFBiz is running.

### Visit OFBiz through your browser

[Order Back Office interface](https://localhost:8443/ordermgr)

[Accounting Back Office interface](https://localhost:8443/accounting)

[Administrator interface](https://localhost:8443/webtools)

You can log in with the user **admin** and password **ofbiz**.

<!-- endtag: quickstart -->

> **Note** -
> In case if problems visit our [Further reading section](#further-reading).


## Docker

If you want to set and use Docker, [here is the documentation](https://nightlies.apache.org/ofbiz/trunk/readme/html5/DOCKER.html).


## Production setup

> **Note** -
> Currently, deployment configuration is tied to the source code. If you want to separate deployment configuration from production code we recommend using Docker, see [Docker](#Docker) section above.

Following is a simple production setup. For more detailed information visit [Apache OFBiz Technical Production Setup Guide](https://cwiki.apache.org/confluence/display/OFBIZ/Apache+OFBiz+Technical+Production+Setup+Guide).

### Package OFBiz

MS Windows: `gradlew distZip`

Unix-like OS: `./gradlew distTar`

### Copy to server

Copy the archive from `build/distributions` directory to the server and unarchive them with `tar xf` or `unzip`.

### Run OFBiz

From the unarchived directory you can run either `bin/ofbiz` shell script or `bin/ofbiz.bat` batch script.

### Install as a service

MS Windows: you can use [nssm](link:https://nssm.cc/usage).

Unix-like OS: [This article](https://cwiki.apache.org/confluence/display/OFBIZ/How+to+run+OFBiz+as+a+Service) might give you an idea, although it seems to be outdated. Either way, you can use the standard mechanism of your distribution, like for example creating an `/etc/systemd/system/ofbiz.service` file.

### Troubleshooting

On Windows you might get the following error when trying to run the `ofbiz.bat` script:
`The input line is too long. The syntax of the command is incorrect.`

The current workaround is to clone the repository and run gradlew commands from the root folder instead.


## Security

> **Caution** -
> You can find more information about security in OFBiz at
> [the site security page](https://ofbiz.apache.org/security.html)


## Build system syntax

All build tasks are executed using the **Gradle** build system which is embedded
in OFBiz. To execute build tasks go to OFBiz top-level directory (folder) and
execute tasks from there.

### Operating System Syntax

The syntax for tasks differ slightly between windows and Unix-like systems

* **Windows**: `gradlew <tasks-in-here>`
* **Unix-like**: `./gradlew <tasks-in-here>`

For the rest of this document, we will use the windows syntax, if you are on a
Unix-like system, you need to add the `./` to gradlew.

### Types of tasks in Gradle

There are two types of tasks designed for OFBiz in Gradle:

* **Standard tasks**: To execute general standard Gradle tasks
* **OFBiz server tasks**: To execute OFBiz startup commands. These tasks start with one of the following words:
    * **ofbiz** : standard server commands
    * **ofbizBackground** : server commands running in a background forked process

Tips:

* OFBiz **server commands** require **"quoting"** the commands. For example:
`gradlew "ofbiz --help"`
* Shortcuts to task names can be used by writing the first letter of every word
in a task name. However, you cannot use the shortcut form for OFBiz server
tasks. Example: `gradlew loadAdminUserLogin -PuserLoginId=myadmin` =
`gradlew lAUL -PuserLoginId=myadmin`
* Dependent tasks can be skipped with the -x switch. Example:
`gradlew build -x test` does not run the tests within the build.

#### Example standard tasks

`gradlew build`

`gradlew cleanAll loadAll testIntegration`

#### Example OFBiz server tasks

`gradlew "ofbiz --help"`

`gradlew "ofbiz --test" --debug-jvm`

`gradlew "ofbizBackground --start --portoffset 10000"`

`gradlew "ofbiz --shutdown --portoffset 10000"`

`gradlew ofbiz` (default is --start)

#### Example mixed tasks (standard and OFBiz server)

`gradlew cleanAll loadAll "ofbiz --start --portoffset 10000"`


## Quick reference

You can use the below common list of tasks as a quick reference for controlling
the system. This document uses the windows task syntax, if you are on a
Unix-like system, you need to add the `./` to gradlew i.e. `./gradlew`

### Help tasks

#### List OFBiz server commands

List all available commands to control the OFBiz server

`gradlew "ofbiz --help"`

#### List build tasks

List all available tasks from the build system

`gradlew tasks`

#### List build projects

List all available projects in the build system

`gradlew projects`

#### Gradle build system help

Show usage and options for the Gradle build system

`gradlew --help`


### Server command tasks

#### Start OFBiz

`gradlew "ofbiz --start"`

start is the default server task so this also works:

`gradlew ofbiz`

#### Shutdown OFBiz

`gradlew "ofbiz --shutdown"`

#### Get OFBiz status

`gradlew "ofbiz --status"`

#### Force OFBiz shutdown

Terminate all running OFBiz server instances by calling the appropriate
operating system kill command. Use this command to force OFBiz termination if
the --shutdown command does not work. Usually this is needed when in the middle
of data loading or testing in OFBiz.

Warning: Be careful in using this command as force termination might lead to inconsistent state / data

`gradlew terminateOfbiz`

#### Start OFBiz in remote debug mode

Starts OFBiz in remote debug mode and waits for debugger or IDEs to connect on
port **5005**

`gradlew ofbiz --debug-jvm`

#### Start OFBiz on a different port

Start OFBiz of the network port offsetted by the range provided in the argument
to --portoffset

`gradlew "ofbiz --start --portoffset 10000"`

#### Start OFBiz in the background

Start OFBiz in the background by forking it to a new process and redirecting the
output to **runtime/logs/console.log**

`gradlew "ofbizBackground --start"`

OR

`gradlew ofbizBackground`

You can also offset the port, for example:

`gradlew "ofbizBackground --start --portoffset 10000"`

#### Passing JVM runtime options to OFBiz

You can pass JVM runtime options by specifying the project property `-PjvmArgs`.

`gradlew ofbiz -PjvmArgs="-Xms1024M -Xmx2048M" -Dsome.parameter=hello`

If you do not specify `jvmArgs`, a default of `-Xms128M -Xmx1024M` is set.


### Data loading tasks

OFBiz contains the following data reader types:

* **seed**: OFBiz and External Seed Data - to be maintained along with source and
updated whenever a system deployment is updated
* **seed-initial**: OFBiz and External Seed Data - to be maintained along with
source like other seed data, but only loaded initially and not updated when a
system is updated except manually reviewing each line
* **demo**: OFBiz Only Demo Data
* **ext**: External General Data (custom)
* **ext-test**: External Test Data (custom)
* **ext-demo**: External Demo Data (custom)
* **tenant**: Data to load into the master tenants database "ofbiztenant". This
data is required to identify where a tenant's database is located. For more
information you can review the relevant
[tenant documentation](https://cwiki.apache.org/confluence/display/OFBIZ/Multitenancy+support)

Available options for the --load-data server command are the following:

* **readers=[name]**: only load data from certain readers separated by comma. e.g.
seed,seed-initial,ext
* **file=[path]**: load a single file from location or several files separated by
commas. e.g. /my/file/1,/my/file/2
* **dir=[path]**: load all data files found in directory
* **component=[name]**: only load data from a specific component. e.g. base
* **delegator=[name]**: use the defined delegator. Default is "default". If the
value passed is **"all-tenants"**, then OFBiz will load the data for all defined
tenants in the system.
* **group=[name]**: override the entity group (org.apache.ofbiz). e.g.
com.example.something
* **timeout=[millis]**: timeout in milliseconds
* **create-pks**: create primary keys
* **drop-pks**: drop primary keys
* **create-constraints**: create indexes and foreign keys after loading
* **drop-constraints**: drop indexes and foreign keys before loading
* **create-fks**: create dummy (placeholder) foreign keys
* **maintain-txs**: maintain timestamps in data file
* **try-inserts**: use mostly inserts
* **repair-columns**: repair column sizes (default is true w/ drop-constraints)
* **continue-on-failure**: By default OFBiz will fail and stop if it is unable to
load any of the files it is attempting to load. By passing this property, OFBiz
will ignore failures and continue loading all files

#### Load specific OFBiz data

You can choose which data readers to pass in the following syntax:

`gradlew "ofbiz --load-data readers=<readers-here-comma-separated>"`

Example:

`gradlew "ofbiz --load-data readers=seed,seed-initial,ext,ext-demo"`

> Beware that copying this command in Microsoft Word will automatically transform
> the double dash in en dashes (Unicode 0x2013: –) Other cases not related to Word
> were also reported. So when this command does not work check that you are using
> dash!

#### Load all OFBiz data

Loads all data sets; meant for initial loading of generic OFBiz data. Can be
applied for development, testing, demonstration, etc. purposes. Be aware that
executing this task can result in your data being overwritten in your database
of choice.

`gradlew loadAll` OR `gradlew "ofbiz --load-data"`

> **CAUTION** - Use with caution in production environments.

#### Load seed data

Load ONLY the seed data (not seed-initial, demo, ext* or anything else); meant
for use after an update of the code to reload the seed data as it is generally
maintained along with the code and needs to be in sync for operation

`gradlew "ofbiz --load-data readers=seed"`

#### Load ext data

Load seed, seed-initial and ext data; meant for manual/generic testing,
development, or going into production with a derived system based on stock OFBiz
where the ext data basically replaces the demo data

`gradlew "ofbiz --load-data readers=seed,seed-initial,ext"`

#### Load ext test data

Load seed, seed-initial, ext and ext-test data; meant for automated testing with
a derived system based on stock OFBiz

`gradlew "ofbiz --load-data readers=seed,seed-initial,ext,ext-test"`

#### Load data from an entity file

Load data from an XML file holding entity data.

`gradlew "ofbiz --load-data file=foo/bar/FileNameHere.xml"`

#### Create a new tenant

Create a new tenant in your environment, create the delegator, load initial data
with admin-user and password (needs multitenant=Y in general.properties). The
following project parameters are passed:

* tenantId: mandatory
* tenantName: optional, default is value of tenantId
* domainName: optional, default is org.apache.ofbiz
* tenantReaders: optional, default value is seed,seed-initial,demo
* dbPlatform: optional, H(H2), M(MySQL), O(Oracle), P(PostgreSQL) (default D)
* dbIp: optional, ip address of the database
* dbUser: optional, username of the database
* dbPassword: optional, password of the database

`gradlew createTenant -PtenantId=mytenant`

`gradlew createTenant -PtenantId=mytenant -PtenantName="My Name" -PdomainName=com.example -PtenantReaders=seed,seed-initial,ext -PdbPlatform=M -PdbIp=127.0.0.1 -PdbUser=mydbuser -PdbPassword=mydbpass`

If run successfully, the system creates a new tenant having:

* delegator: default#$\{tenandId} (e.g. default#mytenant)
* admin user: $\{tenantId}-admin (e.g. mytenant-admin)
* admin user password: ofbiz

#### Load data for a specific tenant

Load data for one specific tenant in a multitenant environment. Note that you
must set multitenant=Y in general.properties and the following project
parameters are passed:

* tenantId (mandatory)
* tenantReaders (optional)
* tenantComponent (optional)

`gradlew loadTenant -PtenantId=mytenant`

`gradlew loadTenant -PtenantId=mytenant -PtenantReaders=seed,seed-initial,demo -PtenantComponent=base`


### Testing tasks

<!-- tag::testingtasks[] -->

#### Execute all unit tests (no need access to the DB)

`gradlew test`

#### Execute all integration tests (need access to the DB)

`gradlew testIntegration`

OR

`gradlew 'ofbiz --test'`

#### Execute integration tests with a different log level

It is possible to start integration tests with a log level different from the
default one. The log levels allowed are listed below from most verbose to least
verbose:

* always
* verbose
* timing
* info
* important
* warning
* error
* fatal

`gradlew "ofbiz --test loglevel=fatal"`

#### Execute an integration test case

Run a test case, in this example the component is "entity" and the case name is
"entity-tests"

> **Warning** -
> If the test fails and you see in the log that the test lacks data in the DB,
> verify that a *TestData.xml is not required in the *Test.xml where the test case is defined.
> In this case you can't use the test case, you need to use the test suite.

`gradlew "ofbiz --test component=entity --test suitename=entitytests --test case=entity-query-tests"`

#### Execute an integration test case in debug mode with verbose log

Listens on port **5005**

`gradlew "ofbiz --test component=entity --test loglevel=verbose" --debug-jvm`

#### Execute a single test method within an integration test case

Requires `case=` (method= narrows that case's class down to one method, so case= is
needed to identify which class that is), and only applies when `case=` resolves to a
`jupiter-test-suite` (JUnit 5) class.

> **Warning** -
> A method run alone this way can behave differently than it does as part of the whole
> class, if that class has methods that implicitly depend on declaration order or on a
> sibling method's side effects.

`gradlew "ofbiz --test component=entity --test suitename=entitytests --test case=entity-query-tests --test method=testSpecificMethod"`

#### Execute an integration test suite

`gradlew "ofbiz --test component=entity --test suitename=entitytests"`

#### Execute an integration test suite in debug mode

Listens on port **5005**

`gradlew "ofbiz --test component=entity --test suitename=entitytests" --debug-jvm`

#### Execute all component tests

`gradlew "ofbiz --test component=entity"`

#### Execute all component tests in debug mode

Listens on port **5005**

`gradlew "ofbiz --test component=entity" --debug-jvm`

<!-- end::testingtasks[] -->


### Miscellaneous tasks

#### Run all tests on a clean system

`gradlew cleanAll loadAll testIntegration`

#### Clean all generated artifacts

`gradlew cleanAll`

#### Refresh the generated artifacts

`gradlew clean build`

#### Create an admin user account

Create an admin user with login name MyUserName and default password with value
"ofbiz". Upon first login OFBiz will request changing the default password

`gradlew loadAdminUserLogin -PuserLoginId=MyUserName`

#### Compile Java without using Xlint output

By default Xlint prints output of all warnings detected by the compiler, and any
warning fails the build. If you want to silence them and let the build pass

`gradlew -PXlint:none build`

#### Run OWASP tool to identify dependency vulnerabilities (CVEs)

The below command activates a gradle plugin (OWASP) and Identifies and reports
known vulnerabilities (CVEs) in OFBiz library dependencies. The task takes time
to complete, and once done, a report will be generated in
$OFBIZ_HOME/build/reports/dependency-check-report.html

`gradlew -PenableOwasp dependencyCheckAnalyze`

#### Setup eclipse project for OFBiz

Setting up OFBiz on eclipse is done by simply running the below command and then
importing the project to eclipse. This command will generate the necessary
**.classpath** and **.project** files for eclipse and it will also make the source
code for external libraries available in eclipse (i.e. you can view source
through Ctrl + Click)

The first time you run this command it will take a long time to execute because
it will download source packages available for project dependencies.

`gradlew eclipse`

#### Package and distribute OFBiz

In order to deploy OFBiz on a target system and in particular in a production
environment without requiring the target system to download Gradle and OFBiz
dependencies from the Internet, it is possible to generate an archive bundling
OFBiz with all the Jars it depends on as a `tar` archive

`gradlew distTar`

or as a `zip` archive.

`gradlew distZip`

Those archives are available in the `build/distributions` directory.  To run
OFBiz from those archive you must first unarchive them with `tar xf` or `unzip`
and then from that directory you can run either `bin/ofbiz` shell script or
`bin/ofbiz.bat` batch script with the appropriate ofbiz options.


## OFBiz applications

OFBiz business applications live in the separate
[ofbiz-applications](https://github.com/apache/ofbiz-applications) repository.
They are not included in this repository and must be loaded separately before
building or running OFBiz.

### Pull all official applications from source control

Download all official applications from source control and place them in /applications.
It handles branch switches automatically.

> **Caution** -
> This task deletes the /applications directory and replaces it with the official applications.

> **Important** -
> You need to use the last Git version, at least a 2.26 version

MS Windows: `pullAllApplicationsSource`

Unix-like OS: `./pullAllApplicationsSource.sh`


## OFBiz plugin system

OFBiz provides an extension mechanism through plugins. Plugins are standard
OFBiz components that reside in the plugins directory. Plugins can be added
manually or fetched from a maven repository. The standard tasks for managing
plugins are listed below.

> **Note** -
> OFBiz plugin versions follow [Semantic Versioning
> 2.0.0](http://semver.org/)

### Pull (download and install) a plugin automatically

Download a plugin with all its dependencies (plugins) and install them
one-by-one starting with the dependencies and ending with the plugin itself.

`gradlew pullPlugin -PdependencyId="org.apache.ofbiz.plugin:myplugin:0.1.0"`

If the plugin resides in a custom maven repository (not jcenter or localhost)
then you can use specify the repository using below command:

`gradlew pullPlugin -PrepoUrl="http://www.example.com/custom-maven" -PdependencyId="org.apache.ofbiz.plugin:myplugin:0.1.0"`

If you need username and password to access the custom repository:

`gradlew pullPlugin -PrepoUrl="http://www.example.com/custom-maven" -PrepoUser=myuser -PrepoPassword=mypassword -PdependencyId="org.apache.ofbiz.plugin:myplugin:0.1.0"`

### Pull an official plugin from source control

Download an official plugin from source control and place it in the plugins directory.
It's able to handle branches switches

> **Important** -
> You need to use the last Git version, at least a 2.26 version

MS Windows: `pullPluginSource example`
Unix-like OS: `./pullPluginSource.sh example`

### Pull all official plugins from source control

Download all officially supported plugins from source control and place them in /plugins.
It's able to handle branches switches

> **Caution** -
> This task deletes the /plugins directory and replaces it with the official plugins.

> **Important** -
> You need to use the last Git version, at least a 2.26 version

MS Windows: `pullAllPluginsSource`
Unix-like OS: `./pullAllPluginsSource.sh`


### Install a plugin

If you have a plugin called mycustomplugin and want to install it in OFBiz
follow the below instructions:

* Extract the plugin if it is compressed
* Place the extracted directory into /plugins
* Run the below command

`gradlew installPlugin -PpluginId=myplugin`

The above commands executes the task "install" in the plugin's build.gradle file
if it exists

### Uninstall a plugin

If you have an existing plugin called mycustomplugin and you wish to uninstall
run the below command

`gradlew uninstallPlugin -PpluginId=myplugin`

The above command executes the task "uninstall" in the plugin's build.gradle
file if it exists

### Remove a plugin

Calls **uninstallPlugin** on an existing plugin and then delete it from the
file-system

`gradlew removePlugin -PpluginId=myplugin`

### Create a new plugin

Create a new plugin. The following project parameters are passed:

* pluginId: mandatory
* pluginResourceName: optional, default is the Capitalized value of pluginId
* webappName: optional, default is the value of pluginId
* basePermission: optional, default is the UPPERCASE value of pluginId

`gradlew createPlugin -PpluginId=myplugin`

`gradlew createPlugin -PpluginId=myplugin -PpluginResourceName=MyPlugin -PwebappName=mypluginweb -PbasePermission=MYSECURITY`

The above command creates a new plugin in /plugins/myplugin

### Declare plugin dependencies

A plugin declares the libraries it needs in its own build.gradle with the
`pluginLibsCompile`, `pluginLibsRuntime` and `pluginLibsCompileOnly`
configurations. Plugin sources are compiled by the root project, so these
libraries are resolved with the root project's repositories, and a
`repositories {}` block in the plugin's build.gradle is ignored. A plugin that
needs a library from a repository the root build does not declare adds that
repository to the root project, preferably restricted to the groups it serves:

```groovy
rootProject.repositories {
    maven {
        url = 'https://repo.example.com/maven/'
        content { includeGroup 'com.example' }
    }
}

dependencies {
    pluginLibsCompile 'com.example:mylib:1.0.0'
}
```

### Push a plugin to a repository

This task publishes an OFBiz plugin into a maven package and then uploads it to
a maven repository. Currently, pushing is limited to localhost maven repository
(work in progress). To push a plugin the following parameters are passed:

* pluginId: mandatory
* groupId: optional, defaults to org.apache.ofbiz.plugin
* pluginVersion: optional, defaults to 0.1.0-SNAPSHOT
* pluginDescription: optional, defaults to "Publication of OFBiz plugin
$\{pluginId}"

`gradlew pushPlugin -PpluginId=myplugin`

`gradlew pushPlugin -PpluginId=mycompany -PpluginGroup=com.mycompany.ofbiz.plugin -PpluginVersion=1.2.3 -PpluginDescription="Introduce special functionality X"`


## Miscellaneous Documentation

### Further reading

* [Known issues](https://cwiki.apache.org/confluence/display/OFBIZ/FAQ%2B-%2BTips%2B-%2BTricks%2B-%2BCookbook%2B-%2BHowTo#FAQ-Tips-Tricks-Cookbook-HowTo-Knownissues)
* [Tips and Tricks](https://cwiki.apache.org/confluence/display/OFBIZ/FAQ%2B-%2BTips%2B-%2BTricks%2B-%2BCookbook%2B-%2BHowTo)

### Repository and directory structure

OFBiz is split into three repositories:

* **ofbiz-framework**: Contains the core framework — the engine, services, entities,
and build system that everything else runs on top of
* **ofbiz-applications**: Contains the main business applications — accounting, party,
order, product, manufacturing, and more
* **ofbiz-plugins**: Renamed from "special-purpose" and contains optional
components that are officially supported by the community

Furthermore, the hot-deploy directory is removed as the plugins directory works
as a replacement for both "special-purpose" and "hot-deploy".

If you need to load the components in the applications or plugins directory in a specific order
place a component-load.xml file in that directory listing the order.

To check out all applications from source control use the
**pullAllApplicationsSource** script. **Beware** this deletes a previously existing applications
directory.

To check out a plugin from source control use the Windows or Unix-like **pullPluginSource** script.
To check out all plugins from source control use the
**pullAllPluginsSource** script. **Beware** this deletes a previously existing plugins
directory.

### Running gradle tasks without an Internet connection

OFBiz must run with an Internet connection the **first time** it is prepared on
the system because it needs to download all the required dependencies.

After preparing OFBiz the first time correctly, it is possible to run OFBiz
without an Internet connection by using the `--offline` command line switch
which tells Gradle to fetch its dependencies from the cache.

If any dependencies are missing from the cache and you pass `--offline` switch
then the build execution will fail.

### Setup an external database like MySQL, PostgreSQL, etc

To setup an external database instead of the default embedded H2 database, you
will need to follow the following instructions:

1.  Find the JDBC driver suitable for your database using one of the following
options:

    * Search for the JDBC driver in [jcenter](https://bintray.com/bintray/jcenter) and
place it in build.gradle dependencies e.g.
`runtime 'mysql:mysql-connector-java:8.0.30'`
OR
    * Download the JDBC driver jar and place it in $OFBIZ_HOME/lib or the lib
sub-directory of any component

2.  Modify the entityengine.xml file located in
$OFBIZ_HOME/framework/entity/config to switch the default database to the one
you selected. For more details you can read the relevant section in the
[technical setup guide](https://cwiki.apache.org/confluence/display/OFBIZ/Apache+OFBiz+Technical+Production+Setup+Guide).

### Setup gradle tab-completion on Unix-like systems

To get tab completion (auto complete gradle commands by pressing tab) you can
download the script from the below link and place it in the appropriate location
for your system.

[Gradle tab completion](https://edub.me/gradle-completion-bash)

For example, on debian based systems, you can use the following command:

`sudo curl -L -s https://edub.me/gradle-completion-bash -o /etc/bash_completion.d/gradle-tab-completion.bash`


## Crypto notice

This distribution includes cryptographic software. The country in which you
currently reside may have restrictions on the import, possession, use, and/or
re-export to another country, of encryption software. BEFORE using any
encryption software, please check your country's laws, regulations and policies
concerning the import, possession, or use, and re-export of encryption software,
to see if this is permitted. See http://www.wassenaar.org/ for more information.

The U.S. Government Department of Commerce, Bureau of Industry and Security
(BIS), has classified this software as Export Commodity Control Number (ECCN)
5D002.C.1, which includes information security software using or performing
cryptographic functions with asymmetric algorithms. The form and manner of this
Apache Software Foundation distribution makes it eligible for export under the
License Exception ENC Technology Software Unrestricted (TSU) exception (see the
BIS Export Administration Regulations, Section 740.13) for both object code and
source code.

The following provides more details on the included cryptographic software:

* Various classes in OFBiz, including HashCrypt, and BlowFishCrypt use
libraries from the Sun Java JDK API including java.security.* and javax.crypto.*
(the JCE, Java Cryptography Extensions API)
* Other classes such as HttpClient and various related ones use the JSSE (Java
Secure Sockets Extension) API
