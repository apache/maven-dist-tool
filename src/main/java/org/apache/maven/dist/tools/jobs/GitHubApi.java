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
package org.apache.maven.dist.tools.jobs;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;

/**
 * Minimal client for the GitHub REST API, mainly for the Apache repositories.
 */
public final class GitHubApi {
    /**
     * Environment variable with the GitHub API token.
     */
    public static final String TOKEN_ENV = "GITHUB_DISTTOOL_TOKEN";

    private static final String REPOS_URL = "https://api.github.com/repos/";

    private static final String APACHE_OWNER = "apache/";

    private static final Pattern NEXT_PAGE_LINK = Pattern.compile("<([^>]+)>;\\s*rel=\"next\"");

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final HttpClient CLIENT = HttpClient.newHttpClient();

    private GitHubApi() {}

    /**
     * Whether a token is available. Anonymous access is limited to 60 requests per hour, which is not enough
     * for all repositories, so the API must not be called without one.
     *
     * @return {@code true} if the token is set
     */
    public static boolean hasToken() {
        return StringUtils.isNotBlank(System.getenv(TOKEN_ENV));
    }

    /**
     * Read all pages of a list resource.
     *
     * @param repository the repository name
     * @param resource the resource below the repository, with at least one query parameter,
     *                 e.g. {@code pulls?state=open}
     * @return the elements of all pages
     * @throws IOException if the resource can't be read
     * @throws InterruptedException if the request is interrupted
     */
    public static List<JsonNode> list(String repository, String resource) throws IOException, InterruptedException {
        if (!hasToken()) {
            throw new IOException(TOKEN_ENV + " is not set");
        }
        List<JsonNode> elements = new ArrayList<>();
        String url = REPOS_URL + APACHE_OWNER + repository + "/" + resource + "&per_page=100";
        while (url != null) {
            HttpResponse<String> response = send(url);
            OBJECT_MAPPER.readTree(response.body()).forEach(elements::add);

            url = response.headers()
                    .firstValue("Link")
                    .map(NEXT_PAGE_LINK::matcher)
                    .filter(Matcher::find)
                    .map(m -> m.group(1))
                    .orElse(null);
        }
        return elements;
    }

    /**
     * Thrown if no more requests are possible until GitHub resets the limit.
     */
    public static class RateLimitException extends IOException {
        private static final long serialVersionUID = 1L;

        /**
         * Create the exception.
         *
         * @param message the message
         */
        public RateLimitException(String message) {
            super(message);
        }
    }

    /**
     * Read a single resource. The token is used if it is set, otherwise the resource is read anonymously. Then only
     * a few requests are possible, see {@link #hasToken()}.
     *
     * @param repository the owner and the name of the repository, e.g. {@code apache/maven}
     * @param resource the resource below the repository, e.g. {@code actions/runs?per_page=10}
     * @return the resource
     * @throws RateLimitException if the limit of requests is reached
     * @throws IOException if the resource can't be read
     * @throws InterruptedException if the request is interrupted
     */
    public static JsonNode read(String repository, String resource) throws IOException, InterruptedException {
        return OBJECT_MAPPER.readTree(
                send(REPOS_URL + repository + "/" + resource).body());
    }

    private static boolean isRateLimitReached(HttpResponse<?> response) {
        // see https://docs.github.com/en/rest/using-the-rest-api/rate-limits-for-the-rest-api
        return response.statusCode() == 429
                || response.statusCode() == HttpURLConnection.HTTP_FORBIDDEN
                        && (response.headers().firstValue("retry-after").isPresent()
                                || response.headers()
                                        .firstValue("x-ratelimit-remaining")
                                        .filter("0"::equals)
                                        .isPresent());
    }

    private static HttpResponse<String> send(String url) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url))
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .timeout(Duration.ofSeconds(60))
                .GET();
        if (hasToken()) {
            request.header("Authorization", "Bearer " + System.getenv(TOKEN_ENV).trim());
        }
        HttpResponse<String> response = CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
        if (isRateLimitReached(response)) {
            throw new RateLimitException("GitHub API rate limit reached for " + url);
        }
        if (response.statusCode() != HttpURLConnection.HTTP_OK) {
            throw new IOException("HTTP " + response.statusCode() + " for " + url);
        }
        return response;
    }
}
