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

package org.apache.ofbiz.webtools

import java.sql.Date
import java.sql.Time
import java.sql.Timestamp

/*
 * Screen of the widget gallery (front-end non-regression fixture) that gives the date widgets typed values, as a form
 * receives them from the entity engine: a Timestamp, a java.sql.Date and a java.sql.Time, not strings.
 *
 * Parameters: epoch (milliseconds, default 2024-03-15 09:30:00 UTC), date (yyyy-MM-dd) and time (HH:mm:ss).
 * The Date and the Time are made as a JDBC driver makes them (valueOf: midnight / the time of the day in the time zone
 * of the JVM).
 */
long epoch = parameters.epoch ? Long.parseLong(parameters.epoch) : 1710495000000L
context.renderMap = [
        tsField  : new Timestamp(epoch),
        dateField: Date.valueOf(parameters.date ?: '2024-03-15'),
        timeField: Time.valueOf(parameters.time ?: '10:30:00')
]
