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
package org.apache.maven.dist.tools.memorycheck;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Result of the memory check of one Maven version.
 *
 * @param name the name of the job, which contains the Maven version
 * @param url the URL of the job
 * @param conclusion the conclusion of the job, e.g. {@code success} or {@code failure}
 * @param allocation the allocated heap, or {@code null} if it is unknown
 */
record JobResult(String name, String url, String conclusion, String allocation) {

    // example: Allocated 4.30 Giga bytes (4 619 214 424 bytes)
    private static final Pattern ALLOCATION = Pattern.compile("Allocated ([\\d.]+) (\\w)\\w+ bytes\\b.*");

    static JobResult of(JsonNode job, JsonNode annotations) {
        return new JobResult(
                job.path("name").asText(),
                job.path("html_url").asText(),
                job.path("conclusion").asText(),
                findAllocation(annotations));
    }

    private static String findAllocation(JsonNode annotations) {
        for (JsonNode annotation : annotations) {
            Matcher matcher = ALLOCATION.matcher(annotation.path("message").asText());
            if (matcher.matches()) {
                return matcher.group(1) + " " + matcher.group(2) + "B";
            }
        }
        return null;
    }

    boolean isSuccess() {
        return "success".equals(conclusion);
    }

    /**
     * Whether the allocation was measured and is too high. A job which failed without a measured allocation has
     * another problem, e.g. Maven could not be built.
     */
    boolean isLimitExceeded() {
        return "failure".equals(conclusion) && allocation != null;
    }
}
