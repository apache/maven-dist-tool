/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.maven.dist.tools.index;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DistCheckIndexPageReportTest {

    private static final LocalDate RELEASE = LocalDate.of(2026, 1, 5);

    @Test
    void sameDayIsSimilar() {
        assertTrue(DistCheckIndexPageReport.isDateSimilar(RELEASE, RELEASE));
    }

    @Test
    void differenceWithinToleranceIsSimilar() {
        assertTrue(DistCheckIndexPageReport.isDateSimilar(RELEASE, LocalDate.of(2026, 1, 19)));
        assertTrue(DistCheckIndexPageReport.isDateSimilar(RELEASE, LocalDate.of(2025, 12, 22)));
    }

    @Test
    void differenceAboveToleranceIsNotSimilar() {
        assertFalse(DistCheckIndexPageReport.isDateSimilar(RELEASE, LocalDate.of(2026, 1, 20)));
        assertFalse(DistCheckIndexPageReport.isDateSimilar(RELEASE, LocalDate.of(2025, 12, 21)));
    }

    @Test
    void differenceAcrossMonthBoundaryIsSimilar() {
        assertTrue(DistCheckIndexPageReport.isDateSimilar(LocalDate.of(2025, 12, 30), LocalDate.of(2026, 1, 3)));
    }

    @Test
    void sameDayOfOtherMonthIsNotSimilar() {
        // Period.between() returned 0 days for these dates
        assertFalse(DistCheckIndexPageReport.isDateSimilar(RELEASE, LocalDate.of(2026, 3, 5)));
    }

    @Test
    void sameDayOfOtherYearIsNotSimilar() {
        // e.g. maven-source-plugin 4.0.0-beta-1: released 2024-06-26, index page says 2026-06-26
        assertFalse(DistCheckIndexPageReport.isDateSimilar(LocalDate.of(2024, 6, 26), LocalDate.of(2026, 6, 26)));
    }
}
