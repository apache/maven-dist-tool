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
import org.apache.maven.dist.tools.committers.TeamComparison.Member;
import org.apache.maven.model.Developer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TeamComparisonTest {

    private static final Committer PMC = new Committer("id", List.of("LDAP name"), true, null);

    private static final Committer COMMITTER = new Committer("id", List.of("LDAP name"), false, null);

    private static final TeamComparison NO_DIFFERENCE = pomDifferences(List.of(), List.of(), List.of(), List.of());

    private static TeamComparison pomDifferences(
            List<Member> missingPmcMembers,
            List<Member> missingCommitters,
            List<Member> notInLdap,
            List<Member> emeritusInLdap) {
        return new TeamComparison(
                missingPmcMembers, missingCommitters, notInLdap, emeritusInLdap, List.of(), List.of());
    }

    private static TeamComparison compare(Committer committer, String pomRole) {
        return TeamComparison.of(
                committer == null ? List.of() : List.of(committer),
                pomRole == null ? List.of() : List.of(developer(pomRole)),
                committer == null ? Map.of() : Map.of("id", "account"));
    }

    private static Developer developer(String role) {
        Developer developer = new Developer();
        developer.setId("id");
        developer.setName("POM name");
        developer.addRole(role);
        return developer;
    }

    @Test
    void consistentMembers() {
        assertThat(compare(PMC, "PMC Chair")).isEqualTo(NO_DIFFERENCE);
        assertThat(compare(PMC, "PMC Member")).isEqualTo(NO_DIFFERENCE);
        assertThat(compare(COMMITTER, "Committer")).isEqualTo(NO_DIFFERENCE);
        assertThat(compare(null, "Emeritus")).isEqualTo(NO_DIFFERENCE);
    }

    @Test
    void pmcMemberMissingInPom() {
        assertThat(compare(PMC, null))
                .isEqualTo(pomDifferences(
                        List.of(new Member("id", "LDAP name", "maven-pmc", "-")), List.of(), List.of(), List.of()));
        assertThat(compare(PMC, "Committer"))
                .isEqualTo(pomDifferences(
                        List.of(new Member("id", "POM name", "maven-pmc", "Committer")),
                        List.of(),
                        List.of(),
                        List.of()));
    }

    @Test
    void committerMissingInPom() {
        assertThat(compare(COMMITTER, null))
                .isEqualTo(pomDifferences(
                        List.of(), List.of(new Member("id", "LDAP name", "maven", "-")), List.of(), List.of()));
    }

    @Test
    void pomEntryNotInLdap() {
        assertThat(compare(null, "Committer").notInLdap())
                .containsExactly(new Member("id", "POM name", "-", "Committer"));
        assertThat(compare(null, "PMC Member").notInLdap())
                .containsExactly(new Member("id", "POM name", "-", "PMC Member"));
        assertThat(compare(COMMITTER, "PMC Member"))
                .isEqualTo(pomDifferences(
                        List.of(), List.of(), List.of(new Member("id", "POM name", "maven", "PMC Member")), List.of()));
    }

    @Test
    void emeritusStillInLdap() {
        assertThat(compare(COMMITTER, "Emeritus"))
                .isEqualTo(pomDifferences(
                        List.of(), List.of(), List.of(), List.of(new Member("id", "POM name", "maven", "Emeritus"))));
    }

    @Test
    void githubAccountMissing() {
        TeamComparison comparison = TeamComparison.of(List.of(PMC), List.of(developer("PMC Member")), Map.of());
        assertThat(comparison.missingGithubAccounts()).containsExactly(new Member("id", "POM name", "maven-pmc", "-"));
        assertThat(comparison.githubAccountsNotInLdap()).isEmpty();
    }

    @Test
    void emptyGithubAccountIsNotMissing() {
        assertThat(TeamComparison.of(List.of(COMMITTER), List.of(developer("Committer")), Map.of("id", "")))
                .isEqualTo(NO_DIFFERENCE);
    }

    @Test
    void githubAccountNotInLdap() {
        TeamComparison comparison =
                TeamComparison.of(List.of(), List.of(developer("Emeritus")), Map.of("id", "account", "other", ""));
        assertThat(comparison.githubAccountsNotInLdap())
                .containsExactly(new Member("id", "POM name", "-", "account"), new Member("other", "-", "-", "-"));
        assertThat(comparison.missingGithubAccounts()).isEmpty();
    }
}
