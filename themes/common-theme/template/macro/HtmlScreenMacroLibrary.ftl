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
<#macro renderBegin>
<!DOCTYPE html>
</#macro>

<#macro renderEnd>
</#macro>

<#macro renderScreenBegin>
</#macro>

<#macro renderScreenEnd>
</#macro>

<#macro renderSectionBegin boundaryComment>
<#if boundaryComment?has_content>
<!-- ${boundaryComment} -->
</#if>
</#macro>

<#macro renderSectionEnd boundaryComment>
<#if boundaryComment?has_content>
<!-- ${boundaryComment} -->
</#if>
</#macro>

<#macro renderContainerBegin id autoUpdateInterval type="" style="" autoUpdateLink="">
<#if autoUpdateLink?has_content>
<script type="application/javascript">ajaxUpdateAreaPeriodic('${id}', '${autoUpdateLink}', '', '${autoUpdateInterval}');</script>
</#if>
<#if !type?has_content><#local type="div"/> </#if>
<${type}<#if id?has_content> id="${id}"</#if><#if style?has_content> class="${style}"</#if>>
</#macro>
<#macro renderContainerEnd type=""><#if !type?has_content><#local type="div"/> </#if></${type}></#macro>
<#macro renderContentBegin enableEditValue editContainerStyle  editRequest=""><#if editRequest?has_content && "true" == enableEditValue><div class=${editContainerStyle}></#if></#macro>
<#macro renderContentBody></#macro>
<#macro renderContentEnd editMode editContainerStyle  enableEditValue editRequest="" urlString="" >
<#if editRequest?? && "true" == enableEditValue>
<#if urlString??><a href="${urlString}">${editMode}</a><#rt/></#if>
<#if editContainerStyle??></div><#rt/></#if>
</#if>
</#macro>
<#macro renderSubContentBegin editContainerStyle enableEditValue editRequest=""><#if editRequest?? && "true" == enableEditValue><div class="${editContainerStyle}"></#if></#macro>
<#macro renderSubContentBody></#macro>
<#macro renderSubContentEnd editMode editContainerStyle  enableEditValue editRequest="" urlString="">
<#if editRequest?? && "true" == enableEditValue>
<#if urlString??><a href="${urlString}">${editMode}</a><#rt/></#if>
<#if editContainerStyle??></div><#rt/></#if>
</#if>
</#macro>

<#macro renderHorizontalSeparator id="" style=""><hr<#if id?has_content> id="${id}"</#if><#if style?has_content> class="${style}"</#if>/></#macro>

<#macro renderLabel text id="" style="">
  <#if text?has_content>
    <#-- If a label widget has one of the h1-h6 styles, then it is considered block level element.
         Otherwise it is considered an inline element. -->
    <#local idText = ""/>
    <#if id?has_content><#local idText = " id=&quot;${id}&quot;"/></#if>
    <#if style?has_content>
      <#if style=="h1">
        <h1${idText}>${text}</h1>
      <#elseif style=="h2">
        <h2${idText}>${text}</h2>
      <#elseif style=="h3">
        <h3${idText}>${text}</h3>
      <#elseif style=="h4">
        <h4${idText}>${text}</h4>
      <#elseif style=="h5">
        <h5${idText}>${text}</h5>
      <#elseif style=="h6">
        <h6${idText}>${text}</h6>
      <#else>
        <span${idText} class="${style}">${text}</span>
      </#if>
    <#else>
      <span${idText}>${text}</span>
    </#if>
  </#if>
</#macro>

<#macro renderLink parameterList target uniqueItemName linkType actionUrl linkUrl targetWindow="" id="" style="" name="" text="" imgStr="" height="600" width="800">
    <#if "layered-modal" != linkType>
        <#if "hidden-form" == linkType>
            <form method="post" action="${actionUrl}" <#if targetWindow?has_content>target="${targetWindow}"</#if> onsubmit="javascript:submitFormDisableSubmits(this)" name="${uniqueItemName}"><#rt/>
                <#list parameterList as parameter>
                <input name="${parameter.name}" value="${parameter.value?html}" type="hidden"/><#rt/>
                </#list>
            </form><#rt/>
        </#if>
        <a 
            <#if id?has_content>id="${id}"</#if> 
            <#if style?has_content>class="${style}"</#if> 
            <#if name?has_content>name="${name}"</#if> 
            <#if targetWindow?has_content && "update-area" != linkType>target="${targetWindow}"</#if>
            href="<#if "hidden-form"==linkType>javascript:document.${uniqueItemName}.submit()<#else><#if "update-area" == linkType>javascript:ajaxUpdateAreas('${linkUrl}')<#else>${linkUrl}</#if></#if>"><#rt/>
            <#if imgStr?has_content>${imgStr}</#if><#if text?has_content>${text}</#if>
        </a>
    <#else>
        <#local params = "{&quot;presentation&quot;:&quot;layer&quot; ">
        <#if parameterList?has_content>
          <#list parameterList as parameter>
            <#local params += ",&quot;${parameter.name}&quot;: &quot;${parameter.value?html}&quot;">
          </#list>
        </#if>
        <#local params += "}">
        <a href="javascript:void(0);" id="${uniqueItemName}_link"
           data-dialog-params='${params}'
           data-dialog-width="${width}"
           data-dialog-height="${height}"
           data-dialog-url="${target}"
           <#if text?has_content>data-dialog-title="${text}"</#if>
           <#if style?has_content>class="${style}"</#if>>
           <#if text?has_content>${text}</#if></a>
    </#if>
</#macro>

<#macro renderImage src id style wid hgt border alt urlString>
<#if src?has_content>
<img <#if id?has_content>id="${id}"</#if><#if style?has_content> class="${style}"</#if><#if wid?has_content> width="${wid}"</#if><#if hgt?has_content> height="${hgt}"</#if><#if border?has_content> border="${border}"</#if> alt="<#if alt?has_content>${alt}</#if>" src="${urlString}" />
</#if>
</#macro>

<#macro renderContentFrame fullUrl width height border=""><iframe src="${fullUrl}" width="${width}" height="${height}" <#if border?has_content>border="${border}"</#if> /></#macro>
<#macro renderScreenletBegin collapsible saveCollapsed collapsibleAreaId expandToolTip collapseToolTip fullUrlString padded menuString showMore collapsed javaScriptEnabled id="" title="">
<div class="screenlet"<#if id?has_content> id="${id}"</#if>><#rt/>
<#if showMore>
<div class="screenlet-title-bar"><ul><#if title?has_content><li class="h3">${title}</li></#if>
<#if collapsible>
<li class="<#rt/>
<#if collapsed>
collapsed"><a <#if javaScriptEnabled>onclick="javascript:toggleScreenlet(this, '${collapsibleAreaId}', '${saveCollapsed?string}', '${expandToolTip}', '${collapseToolTip}');"<#else>href="${fullUrlString}"</#if><#if expandToolTip?has_content> title="${expandToolTip}"</#if>
<#else>
expanded"><a <#if javaScriptEnabled>onclick="javascript:toggleScreenlet(this, '${collapsibleAreaId}', '${saveCollapsed?string}', '${expandToolTip}', '${collapseToolTip}');"<#else>href="${fullUrlString}"</#if><#if collapseToolTip?has_content> title="${collapseToolTip}"</#if>
</#if>
>&nbsp;</a></li>
</#if>
<#--
<#if !collapsed>
${menuString}
</#if>
 -->
${menuString}
</ul><br class="clear" /></div>
</#if>
<div <#if collapsibleAreaId?has_content> id="${collapsibleAreaId}" <#if collapsed> style="display: none;"</#if></#if><#if padded> class="screenlet-body"<#else> class="screenlet-body no-padding"</#if>>
</#macro>
<#macro renderScreenletSubWidget></#macro>
<#macro renderScreenletEnd></div></div></#macro>
<#macro renderScreenletPaginateMenu lowIndex actualPageSize ofLabel listSize paginateLastStyle paginateLastLabel paginateNextStyle paginateNextLabel paginatePreviousLabel paginateFirstLabel firstLinkUrl="" lastLinkUrl="" nextLinkUrl="" previousLinkUrl="" paginatePreviousStyle="" paginateFirstStyle="">
    <li class="${paginateLastStyle}<#if !lastLinkUrl?has_content> disabled</#if>"><#if lastLinkUrl?has_content><a href="${lastLinkUrl}">${paginateLastLabel}</a><#else>${paginateLastLabel}</#if></li>
    <li class="${paginateNextStyle}<#if !nextLinkUrl?has_content> disabled</#if>"><#if nextLinkUrl?has_content><a href="${nextLinkUrl}">${paginateNextLabel}</a><#else>${paginateNextLabel}</#if></li>
    <#if (listSize?number > 0) ><li>${lowIndex?number + 1} - ${lowIndex?number + actualPageSize?number} ${ofLabel} ${listSize}</li><#rt/></#if>
    <li class="${paginatePreviousStyle?default("nav-previous")}<#if !previousLinkUrl?has_content> disabled</#if>"><#if previousLinkUrl?has_content><a href="${previousLinkUrl}">${paginatePreviousLabel}</a><#else>${paginatePreviousLabel}</#if></li>
    <li class="${paginateFirstStyle?default("nav-first")}<#if !firstLinkUrl?has_content> disabled</#if>"><#if firstLinkUrl?has_content><a href="${firstLinkUrl}">${paginateFirstLabel}</a><#else>${paginateFirstLabel}</#if></li>
</#macro>

<#macro renderPortalPageBegin originalPortalPageId portalPageId confMode="false" addColumnLabel="Add column" addColumnHint="Add a new column to this portal">
  <#if "true" == confMode>
    <a class="buttontext" href="javascript:document.forms['addColumn_${portalPageId?js_string?html}'].submit()" title="${addColumnHint?html}">${addColumnLabel?html}</a> <b>PortalPageId: ${portalPageId?html}</b>
    <form method="post" action="addPortalPageColumn" name="addColumn_${portalPageId?html}">
      <input name="portalPageId" value="${portalPageId?html}" type="hidden"/>
    </form>
  </#if>
  <table width="100%">
    <tr>
</#macro>

<#macro renderPortalPageEnd>
    </tr>
  </table>
</#macro>

<#macro renderPortalPageColumnBegin originalPortalPageId portalPageId columnSeqId confMode="false" width="auto" delColumnLabel="Delete column" delColumnHint="Delete this column" addPortletLabel="Add portlet" addPortletHint="Add a new portlet to this column" colWidthLabel="Col. width:" setColumnSizeHint="Set column size">
  <#local columnKey = portalPageId+columnSeqId>
  <#local columnKeyFields = '<input name="portalPageId" value="' + (portalPageId?html) + '" type="hidden"/><input name="columnSeqId" value="' + (columnSeqId?html) + '" type="hidden"/>'>
  <script type="application/javascript">
    if (typeof SORTABLE_COLUMN_LIST != "undefined") {
      if (SORTABLE_COLUMN_LIST == null) {
        SORTABLE_COLUMN_LIST = "#portalColumn_${columnSeqId?js_string}";
      } else {
        SORTABLE_COLUMN_LIST += ", #portalColumn_${columnSeqId?js_string}";
      }
    }
  </script>
  <td class="portal-column<#if "true" == confMode>-config</#if> connectedSortable" style="vertical-align: top; <#if width?has_content> width:${width?html};</#if>" id="portalColumn_${columnSeqId?html}">
    <#if "true" == confMode>
      <div class="portal-column-config-title-bar">
        <ul>
          <li>
            <form method="post" action="deletePortalPageColumn" name="delColumn_${columnKey?html}">
              ${columnKeyFields}
            </form>
            <a class="buttontext" href="javascript:document.forms['delColumn_${columnKey?js_string?html}'].submit()" title="${delColumnHint?html}">${delColumnLabel?html}</a>
          </li>
          <li>
            <form method="post" action="addPortlet" name="addPortlet_${columnKey?html}">
              ${columnKeyFields}
            </form>
            <a class="buttontext" href="javascript:document.forms['addPortlet_${columnKey?js_string?html}'].submit()" title="${addPortletHint?html}">${addPortletLabel?html}</a>
          </li>
          <li>
            <form method="post" action="editPortalPageColumnWidth" name="setColumnSize_${columnKey?html}">
              ${columnKeyFields}
            </form>
            <a class="buttontext" href="javascript:document.forms['setColumnSize_${columnKey?js_string?html}'].submit()" title="${setColumnSizeHint?html}">${colWidthLabel?html}: ${width?html}</a>
          </li>
        </ul>
      </div>
      <br class="clear"/>
    </#if>
</#macro>

<#macro renderPortalPageColumnEnd>
  </td>
</#macro>

<#macro renderPortalPagePortletBegin originalPortalPageId portalPageId portalPortletId portletSeqId prevPortletId="" prevPortletSeqId="" nextPortletId="" nextPortletSeqId="" columnSeqId="" prevColumnSeqId="" nextColumnSeqId="" confMode="false" delPortletHint="Remove this portlet" editAttribute="false" editAttributeHint="Edit portlet parameters">
  <#local portletKey = portalPageId+portalPortletId+portletSeqId>
  <#local portletKeyFields = '<input name="portalPageId" value="' + (portalPageId?html) + '" type="hidden"/><input name="portalPortletId" value="' + (portalPortletId?html) + '" type="hidden"/><input name="portletSeqId" value="' + (portletSeqId?html) + '" type="hidden"/>'>
  <div id="PP_${portletKey?html}" name="portalPortlet" class="noClass" portalPageId="${portalPageId?html}" portalPortletId="${portalPortletId?html}" columnSeqId="${columnSeqId?html}" portletSeqId="${portletSeqId?html}">
    <#if "true" == confMode>
      <div class="portlet-config" id="PPCFG_${portletKey?html}">
        <div class="portlet-config-title-bar">
          <ul>
            <li class="title">Portlet : [${portalPortletId?html}]</li>
            <li class="remove">
              <form method="post" action="deletePortalPagePortlet" name="delPortlet_${portletKey?html}">
                ${portletKeyFields}
              </form>
              <a href="javascript:document.forms['delPortlet_${portletKey?js_string?html}'].submit()" title="${delPortletHint?html}">&nbsp;&nbsp;&nbsp;</a>
            </li>
            <#if "true" == editAttribute>
              <li class="edit">
                <form method="post" action="editPortalPortletAttributes" name="editPortlet_${portletKey?html}">
                  ${portletKeyFields}
                </form>
                <a href="javascript:document.forms['editPortlet_${portletKey?js_string?html}'].submit()" title="${editAttributeHint?html}">&nbsp;&nbsp;&nbsp;</a>
              </li>
            </#if>
            <#if prevColumnSeqId?has_content>
              <li class="move-left">
                <form method="post" action="updatePortletSeqDragDrop" name="movePortletLeft_${portletKey?html}">
                  <input name="o_portalPageId" value="${portalPageId?html}" type="hidden"/>
                  <input name="o_portalPortletId" value="${portalPortletId?html}" type="hidden"/>
                  <input name="o_portletSeqId" value="${portletSeqId?html}" type="hidden"/>
                  <input name="destinationColumn" value="${prevColumnSeqId?html}" type="hidden"/>
                  <input name="mode" value="DRAGDROPBOTTOM" type="hidden"/>
                </form>
                <a href="javascript:document.forms['movePortletLeft_${portletKey?js_string?html}'].submit()">&nbsp;&nbsp;&nbsp;</a></li>
            </#if>
            <#if nextColumnSeqId?has_content>
              <li class="move-right">
                <form method="post" action="updatePortletSeqDragDrop" name="movePortletRight_${portletKey?html}">
                  <input name="o_portalPageId" value="${portalPageId?html}" type="hidden"/>
                  <input name="o_portalPortletId" value="${portalPortletId?html}" type="hidden"/>
                  <input name="o_portletSeqId" value="${portletSeqId?html}" type="hidden"/>
                  <input name="destinationColumn" value="${nextColumnSeqId?html}" type="hidden"/>
                  <input name="mode" value="DRAGDROPBOTTOM" type="hidden"/>
                </form>
                <a href="javascript:document.forms['movePortletRight_${portletKey?js_string?html}'].submit()">&nbsp;&nbsp;&nbsp;</a></li>
            </#if>
            <#if prevPortletId?has_content>
              <li class="move-up">
                <form method="post" action="updatePortletSeqDragDrop" name="movePortletUp_${portletKey?html}">
                  <input name="o_portalPageId" value="${portalPageId?html}" type="hidden"/>
                  <input name="o_portalPortletId" value="${portalPortletId?html}" type="hidden"/>
                  <input name="o_portletSeqId" value="${portletSeqId?html}" type="hidden"/>
                  <input name="d_portalPageId" value="${portalPageId?html}" type="hidden"/>
                  <input name="d_portalPortletId" value="${prevPortletId?html}" type="hidden"/>
                  <input name="d_portletSeqId" value="${prevPortletSeqId?html}" type="hidden"/>
                  <input name="mode" value="DRAGDROPBEFORE" type="hidden"/>
                </form>
                <a href="javascript:document.forms['movePortletUp_${portletKey?js_string?html}'].submit()">&nbsp;&nbsp;&nbsp;</a></li>
            </#if>
            <#if nextPortletId?has_content>
              <li class="move-down">
                <form method="post" action="updatePortletSeqDragDrop" name="movePortletDown_${portletKey?html}">
                  <input name="o_portalPageId" value="${portalPageId?html}" type="hidden"/>
                  <input name="o_portalPortletId" value="${portalPortletId?html}" type="hidden"/>
                  <input name="o_portletSeqId" value="${portletSeqId?html}" type="hidden"/>
                  <input name="d_portalPageId" value="${portalPageId?html}" type="hidden"/>
                  <input name="d_portalPortletId" value="${nextPortletId?html}" type="hidden"/>
                  <input name="d_portletSeqId" value="${nextPortletSeqId?html}" type="hidden"/>
                  <input name="mode" value="DRAGDROPAFTER" type="hidden"/>
                </form>
                <a href="javascript:document.forms['movePortletDown_${portletKey?js_string?html}'].submit()">&nbsp;&nbsp;&nbsp;</a></li>
            </#if>
          </ul>
          <br class="clear"/>
        </div>
      </#if>
</#macro>

<#macro renderPortalPagePortletEnd confMode="false">
  </div>
  <#if "true" == confMode>
    </div>
  </#if>
</#macro>

<#macro renderColumnContainerBegin id="" style="">
  <table cellspacing="0"<#if id?has_content> id="${id}"</#if><#if style?has_content> class="${style}"</#if>>
  <tr>
</#macro>

<#macro renderColumnContainerEnd>
  </tr>
  </table>
</#macro>

<#macro renderColumnBegin id="" style="">
  <td<#if id?has_content> id="${id}"</#if><#if style?has_content> class="${style}"</#if>>
</#macro>

<#macro renderColumnEnd>
  </td>
</#macro>