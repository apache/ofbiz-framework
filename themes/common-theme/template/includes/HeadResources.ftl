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
  2. layoutSettings.javaScripts       : the scripts declared by the screens (<set field="layoutSettings.javaScripts[]" .../>),
                                        for the components that only some screens use (map, tree, chart...).
  3. layoutSettings.styleSheets       : the style sheets declared by the screens
  4. layoutSettings.VT_STYLESHEET     : the style sheets of the theme (Theme.xml)
  5. the right-to-left style sheets (only when the language is written from right to left, langDir = "rtl")
  6. layoutSettings.VT_EXTRA_HEAD, layoutSettings.WEB_ANALYTICS

Expects the variable langDir ("ltr" or "rtl") to be set by the including template.
-->
<#if layoutSettings.VT_HDR_JAVASCRIPT?has_content>
    <#list layoutSettings.VT_HDR_JAVASCRIPT as javaScript>
    <script src="<@ofbizContentUrl>${StringUtil.wrapString(javaScript)}</@ofbizContentUrl>" type="text/javascript"></script>
    </#list>
</#if>
<#if layoutSettings.javaScripts?has_content>
    <#-- use a Set to make sure each javascript is declared only once, but iterate the list to maintain the correct order -->
    <#assign javaScriptsSet = Static["org.apache.ofbiz.base.util.UtilMisc"].toSet(layoutSettings.javaScripts)/>
    <#list layoutSettings.javaScripts as javaScript>
        <#if javaScriptsSet.contains(javaScript)>
            <#assign nothing = javaScriptsSet.remove(javaScript)/>
    <script src="<@ofbizContentUrl>${StringUtil.wrapString(javaScript)}</@ofbizContentUrl>" type="text/javascript"></script>
        </#if>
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
