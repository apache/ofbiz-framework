<#--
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
<#--
The scripts and the style sheets of the <head>, in one place for every page layout (full page, lookup, simple page).
Include it from the <head> of the layout; a theme that needs something else just does not use this file.

Order of the resources, from the most general to the most specific:
  1. layoutSettings.VT_HDR_JAVASCRIPT : the scripts of the theme (Theme.xml), loaded on every page. The libraries that
                                        a form field needs (date pickers, rich text, multiple select...) belong here: a
                                        developer must not have to think about them when a form uses such a field.
  2. the files of the language of the user for the libraries above (calendar, time picker, select2)
  3. layoutSettings.javaScripts       : the scripts declared by the screens (<set field="layoutSettings.javaScripts[]" .../>),
                                        for the components that only some screens use (map, tree, chart...).
  4. layoutSettings.styleSheets       : the style sheets declared by the screens
  5. layoutSettings.VT_STYLESHEET     : the style sheets of the theme (Theme.xml)
  6. the right-to-left style sheets (only when the language is written from right to left, langDir = "rtl")
  7. layoutSettings.VT_EXTRA_HEAD, layoutSettings.WEB_ANALYTICS

Expects the variable langDir ("ltr" or "rtl") to be set by the including template.
-->
<#-- a script declared by the theme AND by a screen is loaded once, at its first position -->
<#assign emittedScripts = []/>
<#macro headScript javaScript>
    <#if !emittedScripts?seq_contains(javaScript)>
        <#assign emittedScripts = emittedScripts + [javaScript]/>
    <script src="<@ofbizContentUrl>${StringUtil.wrapString(javaScript)}</@ofbizContentUrl>" type="text/javascript"></script>
    </#if>
</#macro>
<#if layoutSettings.VT_HDR_JAVASCRIPT?has_content>
    <#list layoutSettings.VT_HDR_JAVASCRIPT as javaScript>
        <@headScript javaScript/>
    </#list>
</#if>
<#-- the files of the language of the user for the libraries above: calendar, time picker, select2 -->
<#list ["jquery", "dateTime", "select2"] as library>
    <#assign languageFile = Static["org.apache.ofbiz.common.JsLanguageFilesMappingUtil"].getFile(library, .locale)!""/>
    <#if languageFile?has_content>
        <@headScript languageFile/>
    </#if>
</#list>
<#if layoutSettings.javaScripts?has_content>
    <#list layoutSettings.javaScripts as javaScript>
        <@headScript javaScript/>
    </#list>
</#if>
<#if layoutSettings.styleSheets?has_content>
    <#-- a user-specified "main" style sheet AND a component style sheet can be declared -->
    <#list layoutSettings.styleSheets as styleSheet>
    <link rel="stylesheet" href="<@ofbizContentUrl>${StringUtil.wrapString(styleSheet)}</@ofbizContentUrl>" type="text/css"/>
    </#list>
</#if>
<#if layoutSettings.VT_STYLESHEET?has_content>
    <#list layoutSettings.VT_STYLESHEET as styleSheet>
    <link rel="stylesheet" href="<@ofbizContentUrl>${StringUtil.wrapString(styleSheet)}</@ofbizContentUrl>" type="text/css"/>
    </#list>
</#if>
<#if layoutSettings.rtlStyleSheets?has_content && "rtl" == langDir>
    <#list layoutSettings.rtlStyleSheets as styleSheet>
    <link rel="stylesheet" href="<@ofbizContentUrl>${StringUtil.wrapString(styleSheet)}</@ofbizContentUrl>" type="text/css"/>
    </#list>
</#if>
<#if layoutSettings.VT_RTL_STYLESHEET?has_content && "rtl" == langDir>
    <#list layoutSettings.VT_RTL_STYLESHEET as styleSheet>
    <link rel="stylesheet" href="<@ofbizContentUrl>${StringUtil.wrapString(styleSheet)}</@ofbizContentUrl>" type="text/css"/>
    </#list>
</#if>
<#if layoutSettings.VT_EXTRA_HEAD?has_content>
    <#list layoutSettings.VT_EXTRA_HEAD as extraHead>
    ${extraHead}
    </#list>
</#if>
<#if layoutSettings.WEB_ANALYTICS?has_content>
    <script type="text/javascript">
        <#list layoutSettings.WEB_ANALYTICS as webAnalyticsConfig>
        ${StringUtil.wrapString(webAnalyticsConfig.webAnalyticsCode!)}
        </#list>
    </script>
</#if>
