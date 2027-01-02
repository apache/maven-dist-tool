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
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.apache.maven.artifact.versioning.InvalidVersionSpecificationException;
import org.apache.maven.artifact.versioning.VersionRange;
import org.apache.maven.dist.tools.index.DistCheckIndexPageReport;

/**
 * <p>ConfigurationLineInfo class.</p>
 *
 * @author skygo
 */
public class ConfigurationLineInfo {
    private static final String URLSEP = "/";

    private final String directory;
    private final String groupId;
    private final boolean srcBin;
    private final boolean srcNative;
    private final boolean noCentral;
    private final String groupIndexPageUrl;

    private final String artifactId;
    private final VersionRange versionRange;
    private final String gitRepositoryId;

    private String forceVersion;
    private final String indexPageUrl;
    private LocalDate releaseDate;

    /**
     * <p>Constructor for ConfigurationLineInfo based on a /directory entry.</p>
     *
     * @param infos an array of {@link java.lang.String} objects
     */
    public ConfigurationLineInfo(String[] infos) {
        this.directory = infos[0].replace('/', ' ').replace(':', ' ').trim();
        String g = infos[1];
        int index = g.indexOf(':');
        this.groupId = (index < 0) ? g : g.substring(0, index);
        Set<String> params = new HashSet<String>(Arrays.asList(infos).subList(2, infos.length));
        this.srcBin = params.remove("src+bin");
        this.srcNative = params.remove("src+native");
        this.noCentral = params.remove("no-central");
        this.groupIndexPageUrl = params.isEmpty() ? null : params.iterator().next();

        this.artifactId = (index < 0) ? null : g.substring(index + 1);
        this.versionRange = null;
        this.indexPageUrl = DistCheckIndexPageReport.POMS_INDEX_URL; // in case of group parent pom artifact
        this.gitRepositoryId = toGitRepositoryId(artifactId);
    }

    /**
     * <p>Constructor for ConfigurationLineInfo defining an artifact from a group.</p>
     *
     * @param group a {@link org.apache.maven.dist.tools.ConfigurationLineInfo} object
     * @param infos an array of {@link java.lang.String} objects
     * @throws org.apache.maven.artifact.versioning.InvalidVersionSpecificationException if any.
     */
    public ConfigurationLineInfo(ConfigurationLineInfo group, String[] infos)
            throws InvalidVersionSpecificationException {
        this.directory = group.getDirectory();
        this.groupId = group.getGroupId();
        this.srcBin = group.isSrcBin();
        this.srcNative = group.isSrcNative();
        this.noCentral = group.isNoCentral();
        this.groupIndexPageUrl = group.groupIndexPageUrl;

        this.artifactId = infos[0];
        this.versionRange = (infos.length > 1) ? VersionRange.createFromVersionSpec(infos[1]) : null;
        this.indexPageUrl = group.groupIndexPageUrl;
        this.gitRepositoryId = toGitRepositoryId(artifactId);
    }

    /**
     * <p>Getter for the field <code>indexPageUrl</code>.</p>
     *
     * @return a {@link java.lang.String} object
     */
    public String getIndexPageUrl() {
        return indexPageUrl;
    }

    /**
     * <p>getForcedVersion.</p>
     *
     * @return a {@link java.lang.String} object
     */
    public String getForcedVersion() {
        return forceVersion;
    }

    /**
     * <p>Setter for the field <code>forceVersion</code>.</p>
     *
     * @param forceVersion a {@link java.lang.String} object
     */
    public void setForceVersion(String forceVersion) {
        this.forceVersion = forceVersion;
    }

    /**
     * <p>Getter for the field <code>versionRange</code>.</p>
     *
     * @return a {@link org.apache.maven.artifact.versioning.VersionRange} object
     */
    public VersionRange getVersionRange() {
        return versionRange;
    }

    /**
     * <p>Getter for the field <code>groupId</code>.</p>
     *
     * @return the groupId
     */
    public String getGroupId() {
        return groupId;
    }

    /**
     * <p>Getter for the field <code>artifactId</code>.</p>
     *
     * @return the artifactId
     */
    public String getArtifactId() {
        return artifactId;
    }

    /**
     * <p>Getter for the field <code>directory</code>.</p>
     *
     * @return the directory
     */
    public String getDirectory() {
        return directory;
    }

    /**
     * <p>isSrcBin.</p>
     *
     * @return a boolean
     */
    public boolean isSrcBin() {
        return srcBin;
    }

    /**
     * <p>isSrcNative.</p>
     *
     * @return a boolean
     */
    public boolean isSrcNative() {
        return srcNative;
    }

    /**
     * <p>isNoCentral.</p>
     *
     * @return a boolean
     */
    public boolean isNoCentral() {
        return noCentral;
    }

    /**
     * <p>getBaseURL.</p>
     *
     * @param repoBaseUrl a {@link java.lang.String} object
     * @param folder a {@link java.lang.String} object
     * @return a {@link java.lang.String} object
     */
    public String getBaseURL(String repoBaseUrl, String folder) {
        return repoBaseUrl + groupId.replaceAll("\\.", URLSEP) + URLSEP + artifactId + URLSEP + folder;
    }

    /**
     * <p>getMetadataFileURL.</p>
     *
     * @param repoBaseUrl a {@link java.lang.String} object
     * @return a {@link java.lang.String} object
     */
    public String getMetadataFileURL(String repoBaseUrl) {
        return getBaseURL(repoBaseUrl, "maven-metadata.xml");
    }

    /**
     * <p>getVersionnedFolderURL.</p>
     *
     * @param repoBaseUrl a {@link java.lang.String} object
     * @param version a {@link java.lang.String} object
     * @return a {@link java.lang.String} object
     */
    public String getVersionnedFolderURL(String repoBaseUrl, String version) {
        return getBaseURL(repoBaseUrl, version) + '/';
    }

    String getVersionnedPomFileURL(String repoBaseUrl, String version) {
        return getBaseURL(repoBaseUrl, version + URLSEP + artifactId + "-" + version + ".pom");
    }

    void setReleaseDate(LocalDate releaseDate) {
        this.releaseDate = releaseDate;
    }

    /**
     * Release date of the checked version, i.e. the <code>Last-Modified</code> date of its POM in the repository.
     * This is the date when the release was staged, before the vote started. For artifacts not published to Maven
     * Central it is the date from the release catalog.
     *
     * @return the release date, or <code>null</code> if it is not known
     */
    public LocalDate getReleaseDate() {
        return releaseDate;
    }

    /**
     * Release date of the checked version as ISO date (<code>yyyy-MM-dd</code>).
     *
     * @return the formatted release date, or an empty string if it is not known
     * @see #getReleaseDate()
     */
    public String getReleaseDateText() {
        return (releaseDate == null) ? "" : releaseDate.toString();
    }

    /**
     * <p>getSourceReleaseFilename.</p>
     *
     * @param version a {@link java.lang.String} object
     * @param dist a boolean
     * @return a {@link java.lang.String} object
     */
    public String getSourceReleaseFilename(String version, boolean dist) {
        if ("mvnd".equals(artifactId)) {
            // ignore tar.gz and OS-specific builds, as mvnd is src+native (only one)
            return "maven-mvnd-" + version + "-src.zip";
        }
        return artifactId + "-" + version
                + (srcBin && (dist || !"maven-ant-tasks".equals(artifactId)) ? "-src" : "-source-release") + ".zip";
    }

    public String getGitRepositoryId() {
        return gitRepositoryId;
    }

    public static String toGitRepositoryId(String artifactId) {
        if ((artifactId == null) || artifactId.startsWith("maven-")) {
            if ("maven-archetype-bundles".equals(artifactId)) {
                return "maven-archetypes";
            }
            return artifactId;
        }
        if ("apache-maven".equals(artifactId)) {
            return "maven";
        }
        if ("apache".equals(artifactId)) {
            return "maven-apache-parent";
        }
        if ("apache-resource-bundles".equals(artifactId)) {
            return "maven-apache-resources";
        }
        return "maven-" + artifactId;
    }
}
