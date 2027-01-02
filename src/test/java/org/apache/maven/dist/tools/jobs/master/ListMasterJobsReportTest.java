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
package org.apache.maven.dist.tools.jobs.master;

import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ListMasterJobsReportTest {

    private static final String SUCCESS = "{'result':'SUCCESS','number':7,'timestamp':1766700000000}";

    private static List<Result> build(String repository, String... jobs) throws Exception {
        String json = "{'jobs':[" + String.join(",", jobs) + "]}";
        return new ListMasterJobsReport()
                .buildResults(repository, new ObjectMapper().readTree(json.replace('\'', '"')));
    }

    private static String job(String name, String lastBuild) {
        return "{'name':'" + name + "','url':'https://ci/" + name + "/','lastBuild':" + lastBuild + "}";
    }

    private static List<String> describe(List<Result> results) {
        return results.stream().map(r -> r.getBranch() + " " + r.getStatus()).toList();
    }

    @Test
    void listsMasterAndConfiguredBranches() throws Exception {
        List<Result> results = build(
                "maven",
                job("maven-2.2.x", SUCCESS),
                job("maven-4.0.x", SUCCESS),
                job("maven-3.9.x", SUCCESS),
                job("master", SUCCESS));

        assertEquals(
                List.of("master SUCCESS", "maven-3.9.x SUCCESS", "maven-3.10.x MISSING", "maven-4.0.x SUCCESS"),
                describe(results));
        assertEquals("https://ci/master/7", results.getFirst().getBuildUrl());
        assertNotNull(results.getFirst().getLastBuild());
    }

    @Test
    void listsOnlyMainWithoutConfiguration() throws Exception {
        assertEquals(
                List.of("main SUCCESS"), describe(build("other", job("main", SUCCESS), job("other-4.x", SUCCESS))));
    }

    @Test
    void marksMissingMaster() throws Exception {
        assertEquals(List.of("null MISSING"), describe(build("other", job("mvn4", SUCCESS))));
    }

    @Test
    void readsJobWithoutBuild() throws Exception {
        Result result = build("other", job("master", "null")).getFirst();

        assertEquals("UNKNOWN", result.getStatus());
        assertEquals("https://ci/master/", result.getBuildUrl());
        assertNull(result.getLastBuild());
    }

    @Test
    void readsRunningBuild() throws Exception {
        Result result = build("other", job("master", "{'result':null,'number':8,'timestamp':1766700000000}"))
                .getFirst();

        assertEquals("UNKNOWN", result.getStatus());
        assertEquals("https://ci/master/8", result.getBuildUrl());
    }

    @Test
    void ignoresUnreadableJobs() throws Exception {
        assertEquals(List.of(), new ListMasterJobsReport().buildResults("maven", new ObjectMapper().readTree("{}")));
    }
}
