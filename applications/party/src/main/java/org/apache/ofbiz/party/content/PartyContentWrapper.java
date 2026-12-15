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

package org.apache.ofbiz.party.content;

import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.GeneralException;
import org.apache.ofbiz.base.util.GeneralRuntimeException;
import org.apache.ofbiz.base.util.StringUtil;
import org.apache.ofbiz.base.util.UtilDateTime;
import org.apache.ofbiz.base.util.UtilHttp;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.base.util.cache.UtilCache;
import org.apache.ofbiz.content.content.ContentWorker;
import org.apache.ofbiz.content.content.ContentWrapper;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.entity.condition.EntityCondition;
import org.apache.ofbiz.entity.util.EntityQuery;
import org.apache.ofbiz.service.LocalDispatcher;

/**
 * WorkEffortContentWrapper; gets work effort content for display
 */
public class PartyContentWrapper implements ContentWrapper {

    private static final String MODULE = PartyContentWrapper.class.getName();

    private static final UtilCache<String, String> PARTY_CONTENT_CACHE = UtilCache.createUtilCache("party.content.rendered", true);

    private LocalDispatcher dispatcher;
    private GenericValue party;
    private Locale locale;
    private String mimeTypeId;

    /**
     * Creates a wrapper that renders the content of a party.
     * @param dispatcher the dispatcher used to render the content
     * @param party the {@code Party} value whose content is rendered
     * @param locale the locale the content is rendered for
     * @param mimeTypeId the MIME type the content is rendered as, such as {@code text/html}
     */
    public PartyContentWrapper(LocalDispatcher dispatcher, GenericValue party, Locale locale, String mimeTypeId) {
        this.dispatcher = dispatcher;
        this.party = party;
        this.locale = locale;
        this.mimeTypeId = mimeTypeId;
    }

    /**
     * Creates a wrapper that renders the content of a party for a web request, using the request's dispatcher and
     * locale and the default MIME type of the party's delegator.
     * @param party the {@code Party} value whose content is rendered, not null
     * @param request the HTTP request, read for its {@code dispatcher} attribute and its locale
     */
    public PartyContentWrapper(GenericValue party, HttpServletRequest request) {
        this.dispatcher = (LocalDispatcher) request.getAttribute("dispatcher");
        this.party = party;
        this.locale = UtilHttp.getLocale(request);
        this.mimeTypeId = ContentWrapper.getDefaultMimeTypeId(party.getDelegator());
    }

    /**
     * Get string.
     * @param contentTypeId the content type id
     * @param useCache the use cache
     * @param encoderType the encoder type
     * @return the string
     */
    public String get(String contentTypeId, boolean useCache, String encoderType) {
        return getPartyContentAsText(party, contentTypeId, locale, mimeTypeId, party.getDelegator(), dispatcher, useCache, encoderType);
    }

    @Override
    public StringUtil.StringWrapper get(String contentTypeId, String encoderType) {
        return StringUtil.makeStringWrapper(get(contentTypeId, true, encoderType));
    }

    /**
     * Gets id.
     * @param contentTypeId the content type id
     * @return the id
     */
    public String getId(String contentTypeId) {
        GenericValue partyContent = getFirstPartyContentByType(null, party, contentTypeId, party.getDelegator());
        if (partyContent != null) {
            return partyContent.getString("contentId");
        } else {
            return null;
        }
    }

    /**
     * Gets list.
     * @param contentTypeId the content type id
     * @return the list
     */
    public List<String> getList(String contentTypeId) {
        try {
            return getPartyContentTextList(party, contentTypeId, locale, mimeTypeId, party.getDelegator(), dispatcher);
        } catch (GeneralException | IOException ioe) {
            Debug.logError(ioe, MODULE);
            return null;
        }
    }

    /**
     * Gets content.
     * @param contentId the content id
     * @param useCache the use cache
     * @param encoderType the encoder type
     * @return the content
     */
    public String getContent(String contentId, boolean useCache, String encoderType) {
        return getPartyContentAsText(party, contentId, null, locale, mimeTypeId, party.getDelegator(), dispatcher, useCache, encoderType);
    }

    /**
     * Gets content.
     * @param contentId the content id
     * @param encoderType the encoder type
     * @return the content
     */
    public String getContent(String contentId, String encoderType) {
        return getContent(contentId, true, encoderType);
    }

    // static methods
    /**
     * Renders a given content of a party as text for a web request, using the request's dispatcher and locale, the
     * default MIME type and the rendered-content cache.
     * @param party the {@code Party} value, not null
     * @param partyContentId the {@code contentId} of the party's {@code PartyContent} record to render
     * @param request the HTTP request, read for its {@code dispatcher} attribute and its locale
     * @param encoderType the encoder applied to the result: {@code html}, {@code xml}, {@code url} or {@code string}; none when unknown
     * @return the rendered and encoded content; see
     *     {@link #getPartyContentAsText(GenericValue, String, String, Locale, String, Delegator, LocalDispatcher, boolean, String)}
     */
    public static String getPartyContentAsText(GenericValue party, String partyContentId, HttpServletRequest request, String encoderType) {
        LocalDispatcher dispatcher = (LocalDispatcher) request.getAttribute("dispatcher");
        String mimeTypeId = ContentWrapper.getDefaultMimeTypeId(party.getDelegator());
        return getPartyContentAsText(party, partyContentId, null, UtilHttp.getLocale(request), mimeTypeId, party.getDelegator(), dispatcher,
                true, encoderType);
    }

    /**
     * Renders a given content of a party as text with the default MIME type, using the rendered-content cache.
     * @param party the {@code Party} value, may be null
     * @param partyContentId the {@code contentId} of the party's {@code PartyContent} record to render
     * @param locale the locale the content is rendered for
     * @param dispatcher the dispatcher used to render the content
     * @param encoderType the encoder applied to the result: {@code html}, {@code xml}, {@code url} or {@code string}; none when unknown
     * @return the rendered and encoded content, or {@code null} when {@code party} is null
     */
    public static String getPartyContentAsText(GenericValue party, String partyContentId, Locale locale, LocalDispatcher dispatcher,
                                               String encoderType) {
        return getPartyContentAsText(party, partyContentId, null, locale, null, null, dispatcher, true, encoderType);
    }

    /**
     * Renders the most recent content of a given type of a party as text; see
     * {@link #getPartyContentAsText(GenericValue, String, String, Locale, String, Delegator, LocalDispatcher, boolean, String)}.
     * @param party the {@code Party} value, may be null
     * @param partyContentTypeId the {@code PartyContentType} to render, such as {@code DESCRIPTION}
     * @param locale the locale the content is rendered for
     * @param mimeTypeId the MIME type the content is rendered as; the default one when empty
     * @param delegator the delegator used to read the content; the party's delegator when null
     * @param dispatcher the dispatcher used to render the content
     * @param useCache whether the rendered result is read from and stored in the {@code party.content.rendered} cache
     * @param encoderType the encoder applied to the result: {@code html}, {@code xml}, {@code url} or {@code string}; none when unknown
     * @return the rendered and encoded content, or {@code null} when {@code party} is null
     */
    public static String getPartyContentAsText(GenericValue party, String partyContentTypeId,
            Locale locale, String mimeTypeId, Delegator delegator, LocalDispatcher dispatcher, boolean useCache, String encoderType) {
        return getPartyContentAsText(party, null, partyContentTypeId, locale, mimeTypeId, delegator, dispatcher, useCache, encoderType);
    }

    /**
     * Renders a content of a party as text, selected by {@code contentId} or else as the most recent current
     * {@code PartyContent} of the given type. When nothing is rendered, the value of the party's field named after the
     * content type is used instead. The result is encoded and, unless rendering failed, kept in the
     * {@code party.content.rendered} cache under the content id or type, locale, MIME type and party id.
     * @param party the {@code Party} value, may be null
     * @param contentId the {@code contentId} to render; null to select by {@code partyContentTypeId}
     * @param partyContentTypeId the {@code PartyContentType} to render when {@code contentId} is null
     * @param locale the locale the content is rendered for
     * @param mimeTypeId the MIME type the content is rendered as; the default one when empty
     * @param delegator the delegator used to read the content; the party's delegator when null
     * @param dispatcher the dispatcher used to render the content
     * @param useCache whether the rendered result is read from and stored in the cache
     * @param encoderType the encoder applied to the result: {@code html}, {@code xml}, {@code url} or {@code string}; none when unknown
     * @return the rendered and encoded content, possibly empty, or {@code null} when {@code party} is null
     */
    public static String getPartyContentAsText(GenericValue party, String contentId, String partyContentTypeId,
            Locale locale, String mimeTypeId, Delegator delegator, LocalDispatcher dispatcher, boolean useCache, String encoderType) {
        if (party == null) {
            return null;
        }

        String cacheKey = null;
        if (useCache) {
            if (contentId != null) {
                cacheKey = contentId + CACHE_KEY_SEPARATOR + locale + CACHE_KEY_SEPARATOR + mimeTypeId
                        + CACHE_KEY_SEPARATOR + party.get("partyId");
            } else {
                cacheKey = partyContentTypeId + CACHE_KEY_SEPARATOR + locale + CACHE_KEY_SEPARATOR + mimeTypeId
                        + CACHE_KEY_SEPARATOR + party.get("partyId");
            }

            String cachedValue = PARTY_CONTENT_CACHE.get(cacheKey);
            if (cachedValue != null || PARTY_CONTENT_CACHE.containsKey(cacheKey)) {
                return cachedValue;
            }
        }

        // Get content of given contentTypeId
        String outString = null;
        try {
            Writer outWriter = new StringWriter();
            getPartyContentAsText(contentId, party.getString("partyId"), party, partyContentTypeId, locale, mimeTypeId,
                    delegator, dispatcher, outWriter, false);
            outString = outWriter.toString();
        } catch (GeneralException | IOException e) {
            Debug.logError(e, "Error rendering PartyContent", MODULE);
            useCache = false;
        }

        /* If we did not found any content (or got an error), get the content of a
         * candidateFieldName matching the given contentTypeId
         */
        if (UtilValidate.isEmpty(outString)) {
            outString = ContentWrapper.getCandidateFieldValue(party, partyContentTypeId);
        }
        // Encode found content via given encoderType
        outString = ContentWrapper.encodeContentValue(outString, encoderType);

        if (useCache) {
            PARTY_CONTENT_CACHE.put(cacheKey, outString);
        }
        return outString;
    }

    /**
     * Renders a content of a party to a writer, reading the content records through the entity cache; see
     * {@link #getPartyContentAsText(String, String, GenericValue, String, Locale, String, Delegator, LocalDispatcher, Writer, boolean)}.
     * @param contentId the {@code contentId} to render; null to select by {@code partyContentTypeId}
     * @param partyId the party; taken from {@code party} when null
     * @param party the {@code Party} value, may be null when {@code partyId} and {@code delegator} are given
     * @param partyContentTypeId the {@code PartyContentType} to render when {@code contentId} is null
     * @param locale the locale the content is rendered for
     * @param mimeTypeId the MIME type the content is rendered as; the default one when empty
     * @param delegator the delegator used to read the content; the party's delegator when null
     * @param dispatcher the dispatcher used to render the content
     * @param outWriter the writer the rendered content is written to
     * @throws GeneralException if the content cannot be read or rendered
     * @throws IOException if writing to {@code outWriter} fails
     */
    public static void getPartyContentAsText(String contentId, String partyId, GenericValue party, String partyContentTypeId, Locale locale,
            String mimeTypeId, Delegator delegator, LocalDispatcher dispatcher, Writer outWriter) throws GeneralException, IOException {
        getPartyContentAsText(contentId, partyId, party, partyContentTypeId, locale, mimeTypeId, delegator, dispatcher, outWriter, true);
    }

    /**
     * Renders a content of a party to a writer. The content is the {@code PartyContent} record with the given
     * {@code contentId}, else the most recent current one of the given type, and is rendered with {@code party} and
     * {@code partyContent} in its context. Without such a record, the field named after the content type is read from
     * {@code PartyAndPerson}, then from {@code PartyAndGroup}, and written when not empty.
     * @param contentId the {@code contentId} to render; null to select by {@code partyContentTypeId}
     * @param partyId the party; taken from {@code party} when null
     * @param party the {@code Party} value, may be null when {@code partyId} and {@code delegator} are given
     * @param partyContentTypeId the {@code PartyContentType} to render when {@code contentId} is null
     * @param locale the locale the content is rendered for
     * @param mimeTypeId the MIME type the content is rendered as; the default one when empty
     * @param delegator the delegator used to read the content; the party's delegator when null
     * @param dispatcher the dispatcher used to render the content
     * @param outWriter the writer the rendered content is written to
     * @param cache whether the content records and the rendered content are read through the cache
     * @throws GeneralException if the content cannot be read or rendered
     * @throws IOException if writing to {@code outWriter} fails
     */
    public static void getPartyContentAsText(String contentId, String partyId, GenericValue party, String partyContentTypeId, Locale locale,
            String mimeTypeId, Delegator delegator, LocalDispatcher dispatcher, Writer outWriter, boolean cache)
            throws GeneralException, IOException {
        if (partyId == null && party != null) {
            partyId = party.getString("partyId");
        }

        if (delegator == null && party != null) {
            delegator = party.getDelegator();
        }
        if (delegator == null) {
            throw new GeneralRuntimeException("Unable to find a delegator to use!");
        }

        if (UtilValidate.isEmpty(mimeTypeId)) {
            mimeTypeId = ContentWrapper.getDefaultMimeTypeId(delegator);
        }

        // Honor party content over Party entity fields.
        GenericValue partyContent;
        if (contentId != null) {
            partyContent = EntityQuery.use(delegator).from("PartyContent").where("partyId", partyId, "contentId", contentId).cache(cache).queryOne();
        } else {
            partyContent = getFirstPartyContentByType(partyId, party, partyContentTypeId, delegator);
        }
        if (partyContent != null) {
            /* when rendering the party content, always include the Party and PartyContent
             * records that this comes from
             */
            Map<String, Object> inContext = new HashMap<>();
            inContext.put("party", party);
            inContext.put("partyContent", partyContent);
            ContentWorker.renderContentAsText(dispatcher, partyContent.getString("contentId"), outWriter, inContext, locale, mimeTypeId,
                    null, null, cache);
            // check person and group entity fields, if no content was found
        } else if (partyContentTypeId != null) {
            // first check for a person field
            String candidateValue = ContentWrapper.getCandidateFieldValue(delegator, "PartyAndPerson", EntityCondition
                    .makeCondition("partyId", partyId), partyContentTypeId, cache);
            if (UtilValidate.isEmpty(candidateValue)) {
                // next check for group field
                candidateValue = ContentWrapper.getCandidateFieldValue(delegator, "PartyAndGroup", EntityCondition
                        .makeCondition("partyId", partyId), partyContentTypeId, cache);
            }
            if (UtilValidate.isNotEmpty(candidateValue)) {
                outWriter.write(candidateValue);
            }
        }
    }

    /**
     * Renders every current {@code PartyContent} record of a given type of a party, most recent first, without the
     * rendered-content cache.
     * @param party the {@code Party} value, not null
     * @param partyContentTypeId the {@code PartyContentType} to render
     * @param locale the locale the content is rendered for
     * @param mimeTypeId the MIME type the content is rendered as
     * @param delegator the delegator used to read the {@code PartyContent} records
     * @param dispatcher the dispatcher used to render the content
     * @return the rendered texts, empty when the party has no such content
     * @throws GeneralException if the records cannot be read or a content cannot be rendered
     * @throws IOException if rendering a content fails to write its output
     */
    public static List<String> getPartyContentTextList(GenericValue party, String partyContentTypeId, Locale locale, String mimeTypeId,
                                                       Delegator delegator, LocalDispatcher dispatcher) throws GeneralException, IOException {
        List<GenericValue> partyContentList = EntityQuery.use(delegator).from("PartyContent")
                .where("partyId", party.getString("partyId"), "partyContentTypeId", partyContentTypeId)
                .orderBy("-fromDate")
                .cache(true)
                .filterByDate()
                .queryList();

        List<String> contentList = new LinkedList<>();
        if (partyContentList != null) {
            for (GenericValue partyContent: partyContentList) {
                StringWriter outWriter = new StringWriter();
                Map<String, Object> inContext = new HashMap<>();
                inContext.put("party", party);
                inContext.put("partyContent", partyContent);
                ContentWorker.renderContentAsText(dispatcher, partyContent.getString("contentId"), outWriter, inContext, locale, mimeTypeId,
                        null, null, false);
                contentList.add(outWriter.toString());
            }
        }

        return contentList;
    }

    /**
     * Returns the most recent {@code PartyContent} record of a given type of a party that is current now.
     * @param partyId the party; taken from {@code party} when null
     * @param party the {@code Party} value, may be null when {@code partyId} and {@code delegator} are given
     * @param partyContentTypeId the {@code PartyContentType} to look for, such as {@code LGOIMGURL}
     * @param delegator the delegator used to read {@code PartyContent}; the party's delegator when null
     * @return the {@code PartyContent} value, or {@code null} when there is none or it cannot be read
     * @throws IllegalArgumentException if both {@code delegator} and {@code party} are null
     */
    public static GenericValue getFirstPartyContentByType(String partyId, GenericValue party, String partyContentTypeId, Delegator delegator) {
        return getFirstPartyContentByType(partyId, party, partyContentTypeId, delegator, UtilDateTime.nowTimestamp());
    }

    /**
     * Returns the most recent {@code PartyContent} record of a given type of a party that is current at a given date,
     * read through the entity cache.
     * @param partyId the party; taken from {@code party} when null
     * @param party the {@code Party} value, may be null when {@code partyId} and {@code delegator} are given
     * @param partyContentTypeId the {@code PartyContentType} to look for
     * @param delegator the delegator used to read {@code PartyContent}; the party's delegator when null
     * @param date the date the record must be current at; now when null
     * @return the {@code PartyContent} value, or {@code null} when there is none or it cannot be read
     * @throws IllegalArgumentException if both {@code delegator} and {@code party} are null
     */
    public static GenericValue getFirstPartyContentByType(String partyId, GenericValue party, String partyContentTypeId,
                                                          Delegator delegator, Timestamp date) {
        if (partyId == null && party != null) {
            partyId = party.getString("partyId");
        }

        if (delegator == null && party != null) {
            delegator = party.getDelegator();
        }

        if (delegator == null) {
            throw new IllegalArgumentException("Delegator missing");
        }
        try {
            return EntityQuery.use(delegator).from("PartyContent")
                    .where("partyId", partyId, "partyContentTypeId", partyContentTypeId)
                    .orderBy("-fromDate")
                    .filterByDate(date == null
                            ? UtilDateTime.nowTimestamp()
                            : date)
                    .cache()
                    .queryFirst();
        } catch (GeneralException e) {
            Debug.logError(e, MODULE);
        }
        return null;
    }

    /**
     * Creates a content wrapper for a party and a web request; see {@link #PartyContentWrapper(GenericValue, HttpServletRequest)}.
     * @param party the {@code Party} value whose content is rendered, not null
     * @param request the HTTP request, read for its {@code dispatcher} attribute and its locale
     * @return the new wrapper
     */
    public static PartyContentWrapper makePartyContentWrapper(GenericValue party, HttpServletRequest request) {
        return new PartyContentWrapper(party, request);
    }
}
