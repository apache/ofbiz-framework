/*******************************************************************************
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
package org.apache.ofbiz.order.shoppingcart;

import java.util.Locale;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

import org.apache.ofbiz.base.util.UtilHttp;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.product.store.ProductStoreWorker;
import org.apache.ofbiz.service.LocalDispatcher;
import org.apache.ofbiz.webapp.website.WebSiteWorker;

/**
 * WebShoppingCart.java
 *
 * Extension of {@link org.apache.ofbiz.order.shoppingcart.ShoppingCart ShoppingCart}
 * class which provides web presentation layer specific functionality
 * related specifically to user session information.
 */
@SuppressWarnings("serial")
public class WebShoppingCart extends ShoppingCart {
    public WebShoppingCart(HttpServletRequest request, Locale locale, String currencyUom) {
        // for purchase orders, bill to customer partyId must be set - otherwise, no way to know who we're purchasing for.
        // supplierPartyId is furnished by order manager for PO entry.
        // TODO: refactor constructor and the getCartObject method which calls them to multiple constructors for different types of orders
        super((Delegator) request.getAttribute("delegator"), ProductStoreWorker.getProductStoreId(request),
                WebSiteWorker.getWebSiteId(request),
                locale != null ? locale : ProductStoreWorker.getStoreLocale(request),
                currencyUom != null ? currencyUom : ProductStoreWorker.getStoreCurrencyUomId(request),
                getPurchaseOrderParam(request, "billToCustomerPartyId"),
                getPurchaseOrderParam(request, "supplierPartyId") != null
                        ? getPurchaseOrderParam(request, "supplierPartyId")
                        : getPurchaseOrderParam(request, "billFromVendorPartyId"));

        HttpSession session = request.getSession(true);
        this.setUserLogin((GenericValue) session.getAttribute("userLogin"));
        this.setAutoUserLogin((GenericValue) session.getAttribute("autoUserLogin"));
        this.setOrderPartyId((String) session.getAttribute("orderPartyId"));
    }

    // Only a caller with the ORDERMGR_PURCHASE_CREATE permission (staff entering a purchase order)
    // may set these from a request parameter; trusting them for any other caller (e.g. an anonymous
    // ecommerce shopper) lets a caller poison the cart's own party identity and bypass later
    // "does this belong to the caller" checks.
    private static String getPurchaseOrderParam(HttpServletRequest request, String name) {
        LocalDispatcher dispatcher = (LocalDispatcher) request.getAttribute("dispatcher");
        GenericValue userLogin = (GenericValue) request.getSession(true).getAttribute("userLogin");
        return dispatcher != null && dispatcher.getSecurity().hasEntityPermission("ORDERMGR", "_PURCHASE_CREATE", userLogin)
                ? request.getParameter(name) : null;
    }

    public WebShoppingCart(HttpServletRequest request) {
        this(request, UtilHttp.getLocale(request), UtilHttp.getCurrencyUom(request));
    }

    /** Creates a new cloned ShoppingCart Object. */
    public WebShoppingCart(ShoppingCart cart) {
        super(cart);
    }
}
