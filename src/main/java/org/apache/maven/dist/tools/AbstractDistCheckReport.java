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

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

import org.apache.maven.artifact.repository.ArtifactRepository;
import org.apache.maven.artifact.repository.ArtifactRepositoryPolicy;
import org.apache.maven.artifact.repository.MavenArtifactRepository;
import org.apache.maven.artifact.repository.layout.DefaultRepositoryLayout;
import org.apache.maven.artifact.repository.metadata.Metadata;
import org.apache.maven.artifact.repository.metadata.io.xpp3.MetadataXpp3Reader;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.apache.maven.artifact.versioning.InvalidVersionSpecificationException;
import org.apache.maven.artifact.versioning.VersionRange;
import org.apache.maven.doxia.sink.Sink;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.reporting.AbstractMavenReport;
import org.apache.maven.reporting.MavenReportException;
import org.codehaus.plexus.util.xml.pull.XmlPullParserException;

/**
 * Abstract AbstractDistCheckReport class.
 *
 * @author skygo
 */
public abstract class AbstractDistCheckReport extends AbstractMavenReport {
    private static final String CONF = "dist-tool.conf";

    private static final String EOL = System.getProperty("line.separator");

    /** Version of an artifact without a matching release. */
    static final String NO_VERSION = "NA";

    private ReleaseCatalog releaseCatalog;

    /**
     * Abstract Dist Check Report.
     */
    public AbstractDistCheckReport() {}

    /**
     * URL of repository where artifacts are stored.
     */
    @Parameter(property = "repositoryUrl", defaultValue = "https://repo.maven.apache.org/maven2/")
    protected String repoBaseUrl;

    /**
     * List of configuration line for specific inspection.
     */
    @Parameter(property = "configurationLines", defaultValue = "")
    private List<String> configurationLines;

    /**
     * Failures directory.
     */
    @Parameter(defaultValue = "${project.build.directory}/dist-tool")
    protected File failuresDirectory;

    /**
     * list of artifacts repositories.
     */
    protected List<ArtifactRepository> artifactRepositories = new LinkedList<>();

    /**
     * Location of distribution area (in https://downloads.apache.org/)
     */
    protected String distributionAreaUrl;

    /**
     * Location of svn distribution area (in https://dist.apache.org/repos/dist/release/)
     */
    protected String svnDistAreaUrl;

    /**
     * Path in index page mapping, when path is not the classical /artifact-id/
     * The configuration in <code>dist-tool.conf</code> looks like this:
     * <pre>artifact-id index-path = /directory/</pre>
     */
    protected Map<String, String> paths = new HashMap<String, String>();

    /**
     * Site url mapping, when site url read in pom doesn't get the expected value
     * The configuration in <code>dist-tool.conf</code> looks like this:
     * <pre>artifact-id site = site url
     *artifact-id:version site = site url</pre>
     */
    protected Map<String, String> sites = new HashMap<String, String>();

    /**
     * is it index page check mojo?
     * necessary to only check index page information for plugins marked with asterisk * in db,
     * because they are released as part of a global component (archetype, scm, release, ...)
     *
     * @return if it is a index page check.
     */
    protected abstract boolean isIndexPageCheck();

    /**
     * <p>checkArtifact.</p>
     *
     * @param request a {@link org.apache.maven.dist.tools.ConfigurationLineInfo} object
     * @param repoBase a {@link java.lang.String} object
     * @throws MavenReportException if any.
     */
    protected abstract void checkArtifact(ConfigurationLineInfo request, String repoBase) throws MavenReportException;

    /**
     * <p>getFailuresFilename.</p>
     *
     * @return a {@link java.lang.String} object
     */
    protected abstract String getFailuresFilename();

    /** {@inheritDoc} */
    @Override
    public String getOutputName() {
        return "dist-tool-" + getFailuresFilename().replace(".log", "");
    }

    private void loadConfiguration() throws MavenReportException {
        URL configuration = Thread.currentThread().getContextClassLoader().getResource(CONF);
        try (BufferedReader in = new BufferedReader(new InputStreamReader(configuration.openStream()))) {
            String text;
            while ((text = in.readLine()) != null) {
                configurationLines.add(text);
            }
        } catch (IOException e) {
            throw new MavenReportException("error while reading " + configuration, e);
        }
    }

    private ArtifactRepositoryPolicy newArtifactRepositoryPolicy(boolean enabled) {
        return new ArtifactRepositoryPolicy(
                enabled, ArtifactRepositoryPolicy.UPDATE_POLICY_ALWAYS, ArtifactRepositoryPolicy.CHECKSUM_POLICY_WARN);
    }

    protected void prepareReportData() throws MavenReportException {
        ArtifactRepository aa = new MavenArtifactRepository(
                "central",
                repoBaseUrl,
                new DefaultRepositoryLayout(),
                newArtifactRepositoryPolicy(false),
                newArtifactRepositoryPolicy(true));
        artifactRepositories.add(aa);

        if (configurationLines.isEmpty()) {
            loadConfiguration();
        }

        File failures = getFailuresFile();
        if (failures.exists()) {
            failures.delete();
        } else {
            failuresDirectory.mkdirs();
        }

        ConfigurationLineInfo currentGroup = null;
        for (String line : configurationLines) {
            ConfigurationLineInfo aLine = null;

            String trim = line.trim();

            if ("".equals(trim) || trim.startsWith("##")) {
                // empty line or comment: ignore
                continue;
            }

            getLog().info(line);

            line = trim;

            if (line.startsWith(">")) {
                // parameter
                int index = line.indexOf('=');
                if (index < 0) {
                    throw new MavenReportException("unparseable configuration line, missing '=': " + line);
                }

                String param = line.substring(1, index).trim();
                String value = line.substring(index + 1).trim();

                if ("dist-area".equals(param)) {
                    distributionAreaUrl = value;
                } else if ("svn-dist".equals(param)) {
                    svnDistAreaUrl = value;
                } else if (param.contains(" ")) {
                    // parameter for an artifactId
                    index = param.indexOf(' ');
                    String artifactId = param.substring(0, index);
                    param = param.substring(index).trim();

                    if ("index-path".equals(param)) {
                        paths.put(artifactId, value);
                    } else if ("site".equals(param)) {
                        sites.put(artifactId, value);
                    } else {
                        throw new MavenReportException(
                                "unknown artifact parameter '" + param + "' in configuration line: " + line);
                    }
                } else {
                    throw new MavenReportException("unparseable configuration line: " + line);
                }

                continue;
            } else if (line.startsWith("/")) {
                // definition of a group, in a dist-area directory
                currentGroup = new ConfigurationLineInfo(line.split(" "));

                if (currentGroup.getArtifactId() == null) {
                    continue;
                }

                // check group's parent pom artifact
                aLine = currentGroup;
            } else {
                // artifact definition
                if (line.startsWith("*")) {
                    // special artifact
                    if (!isIndexPageCheck()) {
                        // not check-index-page mojo, so ignore this artifact
                        continue;
                    }

                    // remove the asterisk before running the check
                    line = line.substring(1).trim();
                }

                try {
                    aLine = new ConfigurationLineInfo(currentGroup, line.split(" "));
                } catch (InvalidVersionSpecificationException e) {
                    throw new MavenReportException(e.getMessage());
                }
            }

            checkArtifact(aLine, getVersion(aLine));
        }

        getLog().info("");
    }

    /**
     * Get the current version of an artifact which is not published to Maven Central, and therefore has no
     * maven-metadata.xml, from the release catalog.
     */
    private String getVersionNoCentral(ConfigurationLineInfo aLine) throws MavenReportException {
        if (releaseCatalog == null) {
            // the file is large: download it only once and only if it is needed
            try {
                releaseCatalog = ReleaseCatalog.read();
            } catch (IOException e) {
                throw new MavenReportException("error while reading " + ReleaseCatalog.URL, e);
            }
        }
        Map<String, LocalDate> releases = releaseCatalog.getReleases(aLine.getGitRepositoryId());
        String version = selectVersion(
                aLine, releases.keySet(), ReleaseCatalog.getLatestVersion(releases.keySet()), ReleaseCatalog.URL);
        aLine.setReleaseDate(releases.get(version));
        return version;
    }

    /**
     * Select the version to check: the latest one, restricted to the version range if there is one.
     *
     * @param aLine the artifact, the selected version is set as forced version if there is a version range
     * @param versions the available versions in any order
     * @param latest the latest version, used if there is no version range
     * @param url where the versions were read from
     * @return the version, or <code>NA</code> if there is no matching one
     */
    String selectVersion(ConfigurationLineInfo aLine, Collection<String> versions, String latest, String url) {
        VersionRange range = aLine.getVersionRange();
        if (range == null) {
            return latest;
        }

        String version;
        if (range.hasRestrictions()) {
            List<ArtifactVersion> artifactVersions = new ArrayList<>();
            for (String availableVersion : versions) {
                artifactVersions.add(new DefaultArtifactVersion(availableVersion));
            }
            ArtifactVersion match = range.matchVersion(artifactVersions);
            if (match == null) {
                getLog().error("no version matches " + range + " from " + url + " = " + versions);
            }
            version = (match == null) ? NO_VERSION : match.toString();
        } else {
            version = range.getRecommendedVersion().toString();
        }
        aLine.setForceVersion(version);
        return version;
    }

    private String getVersion(ConfigurationLineInfo aLine) throws MavenReportException {
        if (aLine.isNoCentral()) {
            // not available in Maven Central, cannot use maven-metadata.xml
            return getVersionNoCentral(aLine);
        }
        String metadataUrl = aLine.getMetadataFileURL(repoBaseUrl);
        try (InputStream input = new BufferedInputStream(new URL(metadataUrl).openStream())) {
            MetadataXpp3Reader metadataReader = new MetadataXpp3Reader();
            Metadata metadata = metadataReader.read(input);

            String version = selectVersion(
                    aLine,
                    metadata.getVersioning().getVersions(),
                    metadata.getVersioning().getLatest(),
                    metadataUrl);

            if (getLog().isDebugEnabled()) {
                getLog().debug("  available versions in repository " + repoBaseUrl);
                // revert sort versions (not handling alpha and
                // complex version schemes but more useful versions are displayed left side)
                metadata.getVersioning().getVersions().sort(Collections.reverseOrder());
                getLog().debug("    " + metadata.getVersioning().getVersions());
            }

            if (aLine.getForcedVersion() != null) {
                if (aLine.getVersionRange().hasRestrictions()) {
                    getLog().debug(aLine.getGroupId() + ":" + aLine.getArtifactId()
                            + " metadata latest version value is "
                            + metadata.getVersioning().getLatest()
                            + " but check was restricted to " + aLine.getVersionRange()
                            + " which selected " + aLine.getForcedVersion());
                } else {
                    getLog().info(aLine.getGroupId() + ":" + aLine.getArtifactId()
                            + " metadata latest version value is "
                            + metadata.getVersioning().getLatest()
                            + " but check was manually set to " + aLine.getForcedVersion());
                }
            }

            if (!NO_VERSION.equals(version)) {
                aLine.setReleaseDate(readReleaseDate(aLine.getVersionnedPomFileURL(repoBaseUrl, version)));
            }

            return version;
        } catch (IOException | XmlPullParserException ex) {
            throw new MavenReportException("error while reading " + metadataUrl, ex);
        }
    }

    /**
     * Read the release date of a version from the <code>Last-Modified</code> header of its POM.
     * <code>lastUpdated</code> from <code>maven-metadata.xml</code> cannot be used, as it is the date of the last
     * change of the whole artifact, not of a specific version.
     *
     * @param pomUrl URL of the POM of the version
     * @return the release date, or <code>null</code> if it could not be read
     */
    private LocalDate readReleaseDate(String pomUrl) {
        try {
            HttpURLConnection con =
                    (HttpURLConnection) URI.create(pomUrl).toURL().openConnection();
            con.setRequestMethod("HEAD");
            try {
                if (con.getResponseCode() == HttpURLConnection.HTTP_OK) {
                    LocalDate releaseDate = toReleaseDate(con.getLastModified());
                    if (releaseDate != null) {
                        return releaseDate;
                    }
                }
                getLog().warn("unable to read release date from " + pomUrl + ": HTTP " + con.getResponseCode()
                        + ", Last-Modified " + con.getHeaderField("Last-Modified"));
            } finally {
                con.disconnect();
            }
        } catch (IOException ex) {
            getLog().warn("unable to read release date from " + pomUrl, ex);
        }
        return null;
    }

    /**
     * Convert the value of a <code>Last-Modified</code> header to a date in UTC.
     *
     * @param lastModified milliseconds since the epoch, as returned by {@link HttpURLConnection#getLastModified()}
     * @return the date, or <code>null</code> if the header was missing (value <code>0</code>)
     */
    static LocalDate toReleaseDate(long lastModified) {
        return (lastModified <= 0) ? null : LocalDate.ofInstant(Instant.ofEpochMilli(lastModified), ZoneOffset.UTC);
    }

    /**
     * add an error icon.
     *
     * @param sink doxiasink
     */
    public static void iconError(Sink sink) {
        icon(sink, "icon_error_sml");
    }

    /**
     * add an info icon.
     *
     * @param sink doxiasink
     */
    public static void iconInfo(Sink sink) {
        icon(sink, "icon_info_sml");
    }

    /**
     * add a warning icon.
     *
     * @param sink doxiasink
     */
    public static void iconWarning(Sink sink) {
        icon(sink, "icon_warning_sml");
    }

    /**
     * add an success icon.
     *
     * @param sink doxiasink
     */
    public static void iconSuccess(Sink sink) {
        icon(sink, "icon_success_sml");
    }

    /**
     * add a "remove" icon.
     *
     * @param sink doxiasink
     */
    protected static void iconRemove(Sink sink) {
        icon(sink, "remove");
    }

    private static void icon(Sink sink, String level) {
        sink.figureGraphics("images/" + level + ".gif");
    }

    /**
     * Log and add Error line to logs.txt if not configured to ignore the artifact+version
     *
     * @param cli {@link org.apache.maven.dist.tools.ConfigurationLineInfo}
     * @param version The version.
     * @param ignore the list of ignores.
     * @param message  The message.
     * @return true if real error, or false if ignored
     */
    protected boolean addErrorLine(ConfigurationLineInfo cli, String version, List<String> ignore, String message) {
        if ((ignore != null)
                && (ignore.contains(cli.getArtifactId() + ':' + version) || ignore.contains(cli.getArtifactId()))) {
            getLog().warn(message);
            return false;
        }

        getLog().error(message);

        try (PrintWriter output = new PrintWriter(new OutputStreamWriter(
                Files.newOutputStream(getFailuresFile().toPath(), StandardOpenOption.CREATE, StandardOpenOption.APPEND),
                Charset.defaultCharset()))) {
            output.printf("%s%s", message, EOL);
        } catch (Exception e) {
            getLog().error("Cannot append to " + getFailuresFilename());
        }
        return true;
    }

    private File getFailuresFile() {
        return new File(failuresDirectory, getFailuresFilename());
    }
}
