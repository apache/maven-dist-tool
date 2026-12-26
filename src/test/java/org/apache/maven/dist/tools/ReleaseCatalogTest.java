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
package org.apache.maven.dist.tools;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.maven.dist.tools.source.DistCheckSourceReleaseReport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReleaseCatalogTest {

    private static final String JSON = """
            {
              "maven": {"release": [{"revision": "3.9.16", "created": "2026-05-17"}]},
              "maven-mvnd": {"release": [
                {"revision": "1.0.6", "created": "2026-05-27"},
                {"revision": "1.0.10", "created": "2026-06-27"},
                {"revision": "1.1.0", "created": "2026-12-25"},
                {"revision": "1.1.0-rc-1", "created": "2026-11-25"},
                {"revision": "2.0.0-rc-3", "created": "2025-03-10"},
                {"revision": "2.0.0-rc-1"},
                {"revision": "1.0-m8", "created": "2023-10-26"},
                {"revision": "0.9.0", "created": "2023-01-25"}
              ]}
            }
            """;

    private static Map<String, LocalDate> getReleases(String project) throws Exception {
        return new ReleaseCatalog(new ObjectMapper().readTree(JSON)).getReleases(project);
    }

    @Test
    void readsReleasesOfProject() throws Exception {
        Map<String, LocalDate> releases = getReleases("maven-mvnd");

        assertEquals(
                Set.of("1.0.6", "1.0.10", "1.1.0", "1.1.0-rc-1", "2.0.0-rc-3", "2.0.0-rc-1", "1.0-m8", "0.9.0"),
                releases.keySet());
        assertEquals(LocalDate.of(2026, 5, 27), releases.get("1.0.6"));
        assertNull(releases.get("2.0.0-rc-1"));
    }

    @Test
    void unknownProjectHasNoReleases() throws Exception {
        assertTrue(getReleases("unknown").isEmpty());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "mvnd [1,1.1.0-alpha-1) | 1.0.10",
                "mvnd [1.1,1.99)  | 1.1.0",
                "mvnd [1.99,2.99) | 2.0.0-rc-3",
                "mvnd [3,3.99)    | NA",
                "mvnd 1.0.6       | 1.0.6",
                "mvnd             | 2.0.0-rc-3"
            })
    void selectsLatestVersionInRange(String line, String expected) throws Exception {
        ConfigurationLineInfo group =
                new ConfigurationLineInfo("/mvnd: org.apache.maven.daemon src+native no-central".split(" "));
        Set<String> versions = getReleases("maven-mvnd").keySet();

        AbstractDistCheckReport report = new DistCheckSourceReleaseReport();
        String version = report.selectVersion(
                new ConfigurationLineInfo(group, line.split(" ")),
                versions,
                ReleaseCatalog.getLatestVersion(versions),
                "test");

        assertEquals(expected, version);
    }

    @Test
    void noLatestVersionWithoutReleases() {
        assertEquals("NA", ReleaseCatalog.getLatestVersion(Set.of()));
    }
}
