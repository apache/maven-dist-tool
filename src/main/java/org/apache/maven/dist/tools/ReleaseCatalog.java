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

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLConnection;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.maven.artifact.versioning.ComparableVersion;

/**
 * Releases of the Apache projects from the <a href="https://release-catalog.apache.org/">release catalog</a>.
 */
class ReleaseCatalog {
    static final String URL = "https://release-catalog.apache.org/project_releases.json";

    private static final int TIMEOUT_MILLIS = 60_000;

    private final JsonNode projects;

    ReleaseCatalog(JsonNode projects) {
        this.projects = projects;
    }

    /**
     * Download the catalog.
     *
     * @return the catalog
     * @throws IOException if it can't be read
     */
    static ReleaseCatalog read() throws IOException {
        // JsonRetry can't be used: it sends the credentials for Jenkins
        URLConnection connection = URI.create(URL).toURL().openConnection();
        connection.setConnectTimeout(TIMEOUT_MILLIS);
        connection.setReadTimeout(TIMEOUT_MILLIS);
        try (InputStream input = connection.getInputStream()) {
            return new ReleaseCatalog(new ObjectMapper().readTree(input));
        }
    }

    /**
     * Get the releases of a project.
     *
     * @param project the name of the project, e.g. {@code maven-mvnd}
     * @return the release dates by version, a date is {@code null} if it is unknown
     */
    Map<String, LocalDate> getReleases(String project) {
        Map<String, LocalDate> releases = new HashMap<>();
        for (JsonNode release : projects.path(project).path("release")) {
            String created = release.path("created").asText();
            releases.put(release.path("revision").asText(), created.isEmpty() ? null : LocalDate.parse(created));
        }
        return releases;
    }

    static String getLatestVersion(Collection<String> versions) {
        return versions.stream()
                .map(ComparableVersion::new)
                .max(ComparableVersion::compareTo)
                .map(ComparableVersion::toString)
                .orElse(AbstractDistCheckReport.NO_VERSION);
    }
}
