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
package org.apache.maven.dist.tools.site;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.maven.artifact.versioning.ComparableVersion;

/**
 * Archive of the site of one version of an artifact.
 *
 * @param directory the name of the directory, e.g. {@code maven-clean-plugin-3.4.1}
 * @param artifact the name of the artifact, e.g. {@code maven-clean-plugin}
 * @param version the version, e.g. {@code 3.4.1}
 */
record SiteArchive(String directory, String artifact, String version) {

    // the artifact is missing in some directories, e.g. plugin-testing-archives/3.5.1
    private static final Pattern DIRECTORY = Pattern.compile("(?:(.+?)-)?(\\d+(?:\\.\\d+)*(?:-[A-Za-z].*)?)");

    private static final Pattern MINOR_VERSION = Pattern.compile("\\d+(?:\\.\\d+)?");

    private static final Comparator<SiteArchive> BY_VERSION =
            Comparator.comparing(archive -> new ComparableVersion(archive.version()));

    /**
     * Parse the name of a directory.
     *
     * @param directory the name of the directory
     * @param defaultArtifact the name of the artifact, if the directory consists of the version only
     * @return the archive, or {@code null} if it is not the archive of a version, e.g. {@code scm-LATEST}
     */
    static SiteArchive parse(String directory, String defaultArtifact) {
        Matcher matcher = DIRECTORY.matcher(directory);
        if (directory.contains("LATEST") || !matcher.matches()) {
            return null;
        }
        String artifact = matcher.group(1) == null ? defaultArtifact : matcher.group(1);
        return new SiteArchive(directory, artifact, matcher.group(2));
    }

    /**
     * Get the minor version (x.y). Versions with a single number, e.g. of parent POMs, have no patch releases, so
     * the number itself is returned.
     */
    String minorVersion() {
        Matcher matcher = MINOR_VERSION.matcher(version);
        matcher.lookingAt();
        return matcher.group();
    }

    boolean isPreRelease() {
        return version.contains("-");
    }

    /**
     * Find all archives except the latest one of each minor version. A release is only outdated by a later release,
     * a pre-release also by a later pre-release.
     *
     * @param archives the archives
     * @return the outdated archives, sorted by artifact and version
     */
    static List<Outdated> findOutdated(Collection<SiteArchive> archives) {
        TreeMap<String, TreeMap<ComparableVersion, List<SiteArchive>>> groups = new TreeMap<>();
        for (SiteArchive archive : archives) {
            groups.computeIfAbsent(archive.artifact(), key -> new TreeMap<>())
                    .computeIfAbsent(new ComparableVersion(archive.minorVersion()), key -> new ArrayList<>())
                    .add(archive);
        }

        List<Outdated> outdated = new ArrayList<>();
        for (TreeMap<ComparableVersion, List<SiteArchive>> minorVersions : groups.values()) {
            for (List<SiteArchive> group : minorVersions.values()) {
                group.sort(BY_VERSION);
                SiteArchive latest = group.getLast();
                SiteArchive latestRelease = group.stream()
                        .filter(archive -> !archive.isPreRelease())
                        .reduce((first, second) -> second)
                        .orElse(null);
                for (SiteArchive archive : group) {
                    SiteArchive successor = archive.isPreRelease() ? latest : latestRelease;
                    if (archive != successor) {
                        outdated.add(new Outdated(archive, successor));
                    }
                }
            }
        }
        return outdated;
    }

    /**
     * An archive which can be removed.
     *
     * @param archive the outdated archive
     * @param latest the archive to keep
     */
    record Outdated(SiteArchive archive, SiteArchive latest) {}
}
