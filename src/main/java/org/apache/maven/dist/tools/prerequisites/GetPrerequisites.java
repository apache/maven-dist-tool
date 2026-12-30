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
package org.apache.maven.dist.tools.prerequisites;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.dist.tools.JsoupRetry;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

/**
 * <p>GetPrerequisites class.</p>
 *
 * @author Karl Heinz Marbaiase
 */
public class GetPrerequisites {
    /**
     * Plugins to check. An entry is either the plugin name, if its documentation is published under
     * {@code https://maven.apache.org/plugins/<name>/}, or the documentation path relative to
     * {@code https://maven.apache.org/} (ending with the plugin name), if it is not.
     * <p>
     * TODO Currently hard code should be somehow extracted from the configuration file, see
     * <a href="https://github.com/apache/maven-dist-tool/issues/285">#285</a>
     */
    public static final String[] PLUGIN_NAMES = {
        "maven-acr-plugin",
        //        "maven-ant-plugin", // retired
        "maven-antrun-plugin",
        "archetype/maven-archetype-plugin",
        "maven-artifact-plugin",
        "maven-assembly-plugin",
        "maven-changelog-plugin",
        "maven-changes-plugin",
        "maven-checkstyle-plugin",
        "maven-clean-plugin",
        "maven-compiler-plugin",
        "maven-dependency-plugin",
        "maven-deploy-plugin",
        "maven-doap-plugin",
        // "maven-docck-plugin", retired
        "maven-ear-plugin",
        // "maven-eclipse-plugin", retired
        "maven-ejb-plugin",
        "enforcer/maven-enforcer-plugin",
        "surefire/maven-failsafe-plugin",
        "maven-gpg-plugin",
        "maven-help-plugin",
        "maven-install-plugin",
        "maven-invoker-plugin",
        "maven-jar-plugin",
        "maven-jarsigner-plugin",
        "maven-javadoc-plugin",
        "maven-jdeprscan-plugin",
        "maven-jdeps-plugin",
        "maven-jlink-plugin",
        "maven-jmod-plugin",
        "jxr/maven-jxr-plugin",
        // "maven-linkcheck-plugin", retired
        // "maven-patch-plugin", retired
        // "maven-pdf-plugin", retired
        "plugin-tools/maven-plugin-plugin",
        "plugin-tools/maven-plugin-report-plugin",
        "maven-pmd-plugin",
        "maven-project-info-reports-plugin",
        "maven-rar-plugin",
        "maven-release/maven-release-plugin",
        "maven-remote-resources-plugin",
        // "maven-repository-plugin", retired
        "maven-resources-plugin",
        "scm/maven-scm-plugin",
        "maven-scm-publish-plugin",
        "maven-scripting-plugin",
        "maven-shade-plugin",
        "maven-site-plugin",
        "maven-source-plugin",
        // "maven-stage-plugin", retired
        "surefire/maven-surefire-plugin",
        "surefire/maven-surefire-report-plugin",
        "maven-toolchains-plugin",
        // "maven-verifier-plugin", retired
        "maven-war-plugin",
        "tools/wrapper/maven-wrapper-plugin",
    };

    private static final String SITE_URL = "https://maven.apache.org/";

    private static final String BASEURL = SITE_URL + "plugins/";

    /**
     * Plugin name to documentation path (relative to {@link #SITE_URL}), for plugins that do not use the
     * default location below {@link #BASEURL}.
     */
    private static final Map<String, String> PLUGIN_PATHS = Arrays.stream(PLUGIN_NAMES)
            .filter(entry -> entry.contains("/"))
            .collect(Collectors.toMap(GetPrerequisites::toPluginName, entry -> entry));

    /**
     * JDK versions written with the legacy {@code 1.} prefix that are commonly referred to without it
     * (1.5 = 5 up to 1.8 = 8).
     */
    private static final Pattern LEGACY_JDK_VERSION = Pattern.compile("^1\\.([5-8])$");

    private final Map<String, String> unresolvedPlugins = new LinkedHashMap<>();

    /**
     * Get Prerequisites for the given plugin name.
     */
    public GetPrerequisites() {}

    /**
     * Extract the plugin name from an entry of {@link #PLUGIN_NAMES}.
     *
     * @param entry plugin name or documentation path
     * @return the plugin name
     */
    public static String toPluginName(String entry) {
        return entry.substring(entry.lastIndexOf('/') + 1);
    }

    /**
     * <p>getPluginInfoUrl.</p>
     *
     * @param pluginName a {@link java.lang.String} object
     * @return a {@link java.lang.String} object
     */
    public String getPluginInfoUrl(String pluginName) {
        String path = PLUGIN_PATHS.get(pluginName);
        if (path != null) {
            return SITE_URL + path + "/plugin-info.html";
        }
        return BASEURL + pluginName + "/plugin-info.html";
    }

    /**
     * Plugins whose prerequisites could not be determined by the last call of {@link #getPrequisites()},
     * with the reason.
     *
     * @return plugin name to reason, in the order of {@link #PLUGIN_NAMES}
     */
    public Map<String, String> getUnresolvedPlugins() {
        return Collections.unmodifiableMap(unresolvedPlugins);
    }

    /**
     * Drop the legacy {@code 1.} prefix of a JDK version from 1.5 to 1.8 (e.g. {@code 1.8} becomes {@code 8}).
     * Older versions (e.g. {@code 1.4}) and versions without the prefix are returned unchanged.
     *
     * @param jdkVersion the JDK version as given in the plugin documentation
     * @return the normalized JDK version
     */
    static String normalizeJdkVersion(String jdkVersion) {
        return LEGACY_JDK_VERSION.matcher(jdkVersion.trim()).replaceFirst("$1");
    }

    /**
     * <p>getPluginPrerequisites.</p>
     *
     * @param pluginName a {@link java.lang.String} object
     * @return a {@link org.apache.maven.dist.tools.prerequisites.PluginPrerequisites} object
     * @throws java.io.IOException if any.
     */
    public PluginPrerequisites getPluginPrerequisites(String pluginName) throws IOException {
        String url = getPluginInfoUrl(pluginName);

        Document doc = JsoupRetry.get(url);

        String releaseDate = "?";
        Elements breadcrumbs = doc.select("div[id=breadcrumbs]"); // breadcrumbs
        if (breadcrumbs.size() >= 0) {
            String text = breadcrumbs.get(0).text();
            int index = text.indexOf("Last Published: ");
            releaseDate = text.substring(index + 16).substring(0, 10);
        }

        // select table(s):
        // - first one is the goals table
        // - second one is system requirements
        // - (optional) third one is system requirements history
        Elements select = doc.select("table.bodyTable"); // Stylus skin

        if (select.size() < 1) {
            select = doc.select("table.table-striped"); // Fluido skin
        }

        if (select.size() < 2) {
            throw new IOException("Could not find system requirements table in " + url);
        }

        // extract system requirements
        Element systemRequirementsTable = select.get(1);
        Elements elementsByAttributeA = systemRequirementsTable.getElementsByAttributeValue("class", "a");
        Elements elementsByAttributeB = systemRequirementsTable.getElementsByAttributeValue("class", "b");
        String mavenVersion = elementsByAttributeA.first().text();
        String jdkVersion = elementsByAttributeB.first().text();

        // safeguard in case the rows are swapped
        if (mavenVersion.startsWith("JDK")) {
            String tmp = jdkVersion;
            jdkVersion = mavenVersion;
            mavenVersion = tmp;
        }

        // Leave only version part...
        mavenVersion = mavenVersion.replace("Maven ", "");
        jdkVersion = normalizeJdkVersion(jdkVersion.replace("JDK ", ""));

        String pluginVersion = doc.select("pre").text();
        int index = pluginVersion.indexOf("<version>");
        if (index < 0) {
            pluginVersion = "";
        } else {
            pluginVersion = pluginVersion.substring(index + "<version>".length());
            pluginVersion = pluginVersion.substring(0, pluginVersion.indexOf("</version>"));
        }

        // extract system requirements history
        int systemRequirementsHistorySize = 0;
        String oldest = null;
        if (select.size() > 2) {
            Elements systemRequirementsHistoryTrs = select.get(2).select("tr");
            systemRequirementsHistorySize = systemRequirementsHistoryTrs.size() - 1;

            Elements td = systemRequirementsHistoryTrs
                    .get(systemRequirementsHistorySize)
                    .select("td");
            oldest = "requires Maven " + td.get(1).text() + " + JDK "
                    + normalizeJdkVersion(td.get(2).text());
        }

        return new PluginPrerequisites(
                pluginName,
                pluginVersion,
                releaseDate,
                mavenVersion,
                jdkVersion,
                systemRequirementsHistorySize,
                oldest);
    }

    /**
     * <p>getPrequisites.</p>
     *
     * @return a {@link java.util.List} object
     */
    public List<PluginPrerequisites> getPrequisites() {
        List<PluginPrerequisites> result = new ArrayList<>();
        unresolvedPlugins.clear();

        for (String entry : PLUGIN_NAMES) {
            String pluginName = toPluginName(entry);
            try {
                result.add(getPluginPrerequisites(pluginName));
            } catch (IOException | RuntimeException e) {
                // RuntimeException: unexpected page structure while parsing
                String reason =
                        e.getMessage() != null ? e.getMessage() : e.getClass().getName();
                System.err.println("Could not determine prerequisites of " + pluginName + ": " + reason);
                unresolvedPlugins.put(pluginName, reason);
            }
        }
        return result;
    }

    /**
     * <p>getGroupedPrequisites.</p>
     *
     * @return a {@link java.util.Map} object
     */
    public Map<ArtifactVersion, List<PluginPrerequisites>> getGroupedPrequisites() {
        return getPrequisites().stream().collect(Collectors.groupingBy(PluginPrerequisites::getMavenVersion));
    }
}
