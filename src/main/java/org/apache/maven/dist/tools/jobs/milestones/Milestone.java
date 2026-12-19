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
package org.apache.maven.dist.tools.jobs.milestones;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Open milestone of a Git repository.
 *
 * @param title the title
 * @param url the GitHub page of the milestone
 * @param branch the branch defined in the description, or {@code null} if there is none
 */
public record Milestone(String title, String url, String branch) {
    private static final Pattern BRANCH = Pattern.compile("\\bbranch:[ \\t]*(\\S+)", Pattern.CASE_INSENSITIVE);

    /**
     * Create a milestone, reading the branch from {@code branch: <name>} in the description.
     *
     * @param title the title
     * @param url the GitHub page of the milestone
     * @param description the description, may be {@code null}
     * @return the milestone
     */
    public static Milestone of(String title, String url, String description) {
        Matcher matcher = BRANCH.matcher(description == null ? "" : description);
        return new Milestone(title, url, matcher.find() ? matcher.group(1) : null);
    }
}
