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
package org.apache.maven.dist.tools.source;

import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.apache.maven.dist.tools.ConfigurationLineInfo;
import org.apache.maven.doxia.sink.Sink;
import org.apache.maven.doxia.sink.impl.Xhtml5BaseSink;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DistCheckSourceReleaseReportTest {

    private static List<String> findOld(String group, String artifact, String version, String... hrefs)
            throws Exception {
        ConfigurationLineInfo cli =
                new ConfigurationLineInfo(new ConfigurationLineInfo(group.split(" ")), artifact.split(" "));
        return new DistCheckSourceReleaseReport().findOld(Arrays.asList(hrefs), cli, version);
    }

    @Test
    void oldVersionDirectoryIsFound() throws Exception {
        assertEquals(
                Collections.singletonList("4.0.0-rc-6"),
                findOld(
                        "/maven-4: org.apache.maven src+bin",
                        "apache-maven",
                        "4.0.0-rc-7",
                        "?C=N;O=D",
                        "/maven/",
                        "4.0.0-rc-6/",
                        "4.0.0-rc-6/source/",
                        "4.0.0-rc-7/",
                        "KEYS"));
    }

    @Test
    void parallelLinesDoNotReportEachOther() throws Exception {
        String maven = "/maven-3: org.apache.maven src+bin";
        String[] mavenDirs = {"3.10.2/", "3.10.3/", "3.9.16/"};
        assertEquals(
                Collections.emptyList(), findOld(maven, "apache-maven [3.9.0,3.10.0-alpha-1)", "3.9.16", mavenDirs));
        assertEquals(
                Collections.singletonList("3.10.2"),
                findOld(maven, "apache-maven [3.10.0,3.11.0-alpha-1)", "3.10.3", mavenDirs));

        String mvnd = "/mvnd: org.apache.maven.daemon src+native no-central";
        String[] mvndDirs = {"1.0.5/", "1.0.6/", "2.0.0-rc-3/"};
        assertEquals(Collections.singletonList("1.0.5"), findOld(mvnd, "mvnd [1,1.99)", "1.0.6", mvndDirs));
        assertEquals(Collections.emptyList(), findOld(mvnd, "mvnd [1.99,2.99)", "2.0.0-rc-3", mvndDirs));
    }

    @Test
    void newerOrEqualVersionDirectoryIsNotOld() throws Exception {
        String mvnd = "/mvnd: org.apache.maven.daemon src+native no-central";
        String[] dirs = {"1.0.5/", "1.0.6/", "1.0.6.0/", "1.0.7/", "2.0.0-rc-3/", "2.0.0-rc3/", "2.0.0/"};
        assertEquals(Collections.singletonList("1.0.5"), findOld(mvnd, "mvnd [1,1.99)", "1.0.6", dirs));
        assertEquals(Collections.emptyList(), findOld(mvnd, "mvnd [1.99,2.99)", "2.0.0-rc-3", dirs));
    }

    @Test
    void unreadableParentDirectoryDoesNotStopTheReport(@TempDir File tmp) throws Exception {
        DistCheckSourceReleaseReport report = new DistCheckSourceReleaseReport() {
            {
                distributionAreaUrl = "https://dist/";
                svnDistAreaUrl = "https://svn/";
                failuresDirectory = tmp;
            }

            @Override
            Document read(String url) throws IOException {
                if (url.equals("https://dist/mvnd")) {
                    throw new IOException("503");
                }
                String file = "maven-mvnd-1.0.6-src.zip";
                return Jsoup.parse(
                        "<a href='" + file + "'/><a href='" + file + ".asc'/><a href='" + file + ".sha512'/>");
            }
        };
        ConfigurationLineInfo group =
                new ConfigurationLineInfo("/mvnd: org.apache.maven.daemon src+native no-central".split(" "));

        report.checkArtifact(new ConfigurationLineInfo(group, new String[] {"mvnd", "[1,1.99)"}), "1.0.6");

        CheckSourceReleaseResult result = report.results.get(0);
        assertEquals(Collections.emptyList(), result.dist);
        assertEquals(Collections.emptyList(), result.distOlder);
        assertTrue(result.distOlderFailure.contains("https://dist/mvnd"));
        assertTrue(new File(tmp, DistCheckSourceReleaseReport.FAILURES_FILENAME).length() > 0);
    }

    @Test
    void removalIsOnlySuggestedWhenLatestVersionIsComplete() throws Exception {
        ConfigurationLineInfo group =
                new ConfigurationLineInfo("/mvnd: org.apache.maven.daemon src+native no-central".split(" "));
        ConfigurationLineInfo mvnd = new ConfigurationLineInfo(group, new String[] {"mvnd", "[1,1.99)"});
        CheckSourceReleaseResult result = new CheckSourceReleaseResult(mvnd, "1.0.6");
        result.setDistOlderSourceRelease(Collections.singletonList("1.0.5"));

        List<String> missing = Collections.singletonList("maven-mvnd-1.0.6-src.zip");
        result.setMissingDistSourceRelease(missing);
        result.setMissingSvnDistSourceRelease(missing);
        assertFalse(reportDistCell(result, mvnd).contains("svn rm"));

        // complete in the download area, but not in svn
        result.setMissingDistSourceRelease(Collections.emptyList());
        assertFalse(reportDistCell(result, mvnd).contains("svn rm"));

        result.setMissingSvnDistSourceRelease(Collections.emptyList());
        assertTrue(reportDistCell(result, mvnd).contains("svn rm 1.0.5"));
    }

    private static String reportDistCell(CheckSourceReleaseResult result, ConfigurationLineInfo cli) {
        StringWriter html = new StringWriter();
        Sink sink = new Xhtml5BaseSink(html);
        new DistCheckSourceReleaseReport().reportDistCell(sink, result, cli);
        sink.flush();
        return html.toString();
    }

    @Test
    void oldFilesInFlatDirectoryAreFound() throws Exception {
        assertEquals(
                Arrays.asList(
                        "maven-clean-plugin-3.4.0-source-release.zip",
                        "maven-clean-plugin-3.4.0-source-release.zip.asc"),
                findOld(
                        "/plugins: org.apache.maven.plugins",
                        "maven-clean-plugin [3,3.99]",
                        "3.5.0",
                        "maven-clean-plugin-3.4.0-source-release.zip",
                        "maven-clean-plugin-3.4.0-source-release.zip.asc",
                        "maven-clean-plugin-3.5.0-source-release.zip",
                        "maven-clean-plugin-4.0.0-beta-3-source-release.zip",
                        "maven-compiler-plugin-3.4.0-source-release.zip"));
    }
}
