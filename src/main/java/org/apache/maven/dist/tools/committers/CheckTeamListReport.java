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

import javax.inject.Inject;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import org.apache.maven.dist.tools.IconsUtils;
import org.apache.maven.dist.tools.committers.TeamComparison.Member;
import org.apache.maven.doxia.sink.Sink;
import org.apache.maven.doxia.sink.SinkEventAttributes;
import org.apache.maven.doxia.sink.impl.SinkEventAttributeSet;
import org.apache.maven.model.Developer;
import org.apache.maven.model.io.xpp3.MavenXpp3Reader;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.reporting.AbstractMavenReport;
import org.apache.maven.reporting.AbstractMavenReportRenderer;
import org.apache.maven.reporting.MavenReportException;
import org.codehaus.plexus.util.xml.pull.XmlPullParserException;

/**
 * Check that the team list of the Maven parent POM and the list of GitHub accounts are consistent with the Apache LDAP
 * groups (= the official ASF reference).
 */
@Mojo(name = "check-team-list", requiresProject = false)
public class CheckTeamListReport extends AbstractMavenReport {

    private static final String POM_URL = "https://github.com/apache/maven-parent/blob/master/pom.xml";

    private static final String RAW_POM_URL =
            "https://raw.githubusercontent.com/apache/maven-parent/refs/heads/master/pom.xml";

    private static final String GITHUB_ACCOUNTS_FILE = "committers-githubaccounts.properties";

    private static final String GITHUB_ACCOUNTS_URL =
            "https://github.com/apache/maven-dist-tool/blob/master/src/main/resources/" + GITHUB_ACCOUNTS_FILE;

    private static final String POM_ROLE = "Role in POM";

    private static final String GITHUB_ACCOUNT = "GitHub account";

    private static final String LDAP_GROUP_URL = "https://people.apache.org/committers-by-project.html#";

    private final MavenCommittersRepository mavenCommitters;

    @Inject
    public CheckTeamListReport(MavenCommittersRepository mavenCommitters) {
        this.mavenCommitters = mavenCommitters;
    }

    private static class Renderer extends AbstractMavenReportRenderer {

        private final String title;

        private final TeamComparison comparison;

        Renderer(Sink sink, String title, TeamComparison comparison) {
            super(sink);
            this.title = title;
            this.comparison = comparison;
        }

        @Override
        public String getTitle() {
            return title;
        }

        @Override
        protected void renderBody() {
            startSection("Check Team List");
            sink.paragraph();
            sink.text("This report compares the team list:");
            sink.paragraph_();
            sink.list();
            sink.listItem();
            sink.text("in the ");
            link(POM_URL, "Maven parent POM");
            sink.text(" manually maintained by committers,");
            sink.listItem_();
            sink.listItem();
            sink.text("with the GitHub accounts in ");
            link(GITHUB_ACCOUNTS_URL, GITHUB_ACCOUNTS_FILE);
            sink.listItem_();
            sink.listItem();
            sink.text("with the ASF reference = the Apache LDAP groups ");
            link(LDAP_GROUP_URL + "maven", "maven");
            sink.text(" (committers) and ");
            link(LDAP_GROUP_URL + "maven-pmc", "maven-pmc");
            sink.text(" (PMC members) maintained by.");
            link("https://www.apache.org/dev/pmc.html", "PMC Chair");
            sink.text(" using the ");
            link("https://whimsy.apache.org/roster/committee/", "Whimsy roster");
            sink.text(" tool.");
            sink.listItem_();
            sink.list_();
            sink.paragraph();
            sink.text("Maven project maintains its ");
            link("https://maven.apache.org/project-roles.html", "roles documentation");
            sink.text(" that extends ");
            link("https://www.apache.org/foundation/how-it-works/#roles", "ASF roles");
            sink.text(" common base.");
            sink.paragraph_();
            sink.paragraph();
            sink.text(
                    "Notice that emeritus is an unstrict notion between Maven and ASF: committer emeritus vs PMC emeritus (vs ASF member emeritus)...");
            sink.paragraph_();

            renderMembers(
                    "POM entries without LDAP group membership",
                    "Every PMC member or committer in the POM must be a member of the corresponding LDAP group. "
                            + "Former team members have the role Emeritus.",
                    IconsUtils::error,
                    POM_ROLE,
                    comparison.notInLdap());
            renderMembers(
                    "Emeritus members still in a LDAP group",
                    "Persons with the role Emeritus in the POM are former team members and should not be a member of "
                            + "the LDAP groups anymore.",
                    IconsUtils::warning,
                    POM_ROLE,
                    comparison.emeritusInLdap());
            renderMembers(
                    "LDAP group members missing in the POM",
                    "This is not a problem: being listed in the POM is optional for PMC members and committers. "
                            + "PMC members who are listed in the POM with another role are also shown here.",
                    IconsUtils::success,
                    POM_ROLE,
                    comparison.missingInPom());
            renderMembers(
                    "LDAP group members missing in the GitHub accounts",
                    "Every member of the LDAP groups must have an entry in " + GITHUB_ACCOUNTS_FILE
                            + " to calculate committer stats correctly. The entry may be empty if the account is unknown.",
                    IconsUtils::error,
                    GITHUB_ACCOUNT,
                    comparison.missingGithubAccounts());
            renderMembers(
                    "GitHub accounts without LDAP group membership",
                    "This is not a problem: " + GITHUB_ACCOUNTS_FILE + " may contain former team members.",
                    IconsUtils::success,
                    GITHUB_ACCOUNT,
                    comparison.githubAccountsNotInLdap());
            endSection();
        }

        private void renderMembers(
                String name, String description, Consumer<Sink> icon, String detailsHeader, List<Member> members) {
            startSection(name + " (" + members.size() + ")");
            sink.paragraph();
            (members.isEmpty() ? (Consumer<Sink>) IconsUtils::success : icon).accept(sink);
            sink.text(" " + description);
            sink.paragraph_();

            if (!members.isEmpty()) {
                // same fixed column widths in all tables, instead of stretching them to the page width
                sink.table(style("width: auto;"));
                sink.tableRows(null, false);
                sink.tableRow();
                headerCell("ID", "8em");
                headerCell("Name", "14em");
                headerCell("LDAP group", "8em");
                headerCell(detailsHeader, "8em");
                sink.tableRow_();
                for (Member member : members) {
                    tableRow(new String[] {member.id(), member.name(), member.ldapGroup(), member.details()});
                }
                endTable();
            }
            endSection();
        }

        private void headerCell(String text, String width) {
            sink.tableHeaderCell(style("width: " + width + "; text-align: left;"));
            sink.text(text);
            sink.tableHeaderCell_();
        }

        private static SinkEventAttributes style(String style) {
            SinkEventAttributes attributes = new SinkEventAttributeSet();
            attributes.addAttribute(SinkEventAttributes.STYLE, style);
            return attributes;
        }
    }

    @Override
    protected void executeReport(Locale locale) throws MavenReportException {
        TeamComparison comparison = TeamComparison.of(
                mavenCommitters.getCommitters(), readPomDevelopers(), mavenCommitters.getGithubAccounts());
        new Renderer(getSink(), getName(locale), comparison).render();
    }

    private List<Developer> readPomDevelopers() throws MavenReportException {
        try (InputStream in = URI.create(RAW_POM_URL).toURL().openStream()) {
            return new MavenXpp3Reader().read(in).getDevelopers();
        } catch (IOException | XmlPullParserException e) {
            throw new MavenReportException("Cannot read team list from " + RAW_POM_URL, e);
        }
    }

    @Override
    public String getOutputName() {
        return "dist-tool-check-team-list";
    }

    @Override
    public String getName(Locale locale) {
        return "Dist Tool> Check Team List";
    }

    @Override
    public String getDescription(Locale locale) {
        return "Verification of the team list in the Maven parent POM and the GitHub accounts against the Apache LDAP groups";
    }
}
