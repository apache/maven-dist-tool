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
package org.apache.maven.dist.tools.committers;

import java.util.List;
import java.util.Map;

import org.apache.maven.dist.tools.committers.MavenCommittersRepository.Committer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MLStatsCommitsTest {

    private final MLStatsCommits mlStatsCommits = new MLStatsCommits();

    @Test
    void queriesApacheMailAndRewrittenSenderOnBothLists() {
        Committer committer = new Committer("cstamas", List.of("Tamas Cservenak"), true, "cstamas");

        assertThat(mlStatsCommits.getQueryParamsList(committer))
                .containsExactly(
                        Map.of("list", "commits", "header_from", "cstamas@apache.org"),
                        Map.of("list", "commits", "header_from", "cstamas.apache.org"),
                        Map.of("list", "site-commits", "header_from", "cstamas@apache.org"),
                        Map.of("list", "site-commits", "header_from", "cstamas.apache.org"));
    }
}
