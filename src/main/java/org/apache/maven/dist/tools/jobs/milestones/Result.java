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

import java.util.Collection;
import java.util.List;

/**
 * Open milestones of a Git repository.
 *
 * @param repositoryName the repository name
 * @param releaseDrafterUsed whether the repository has a Release Drafter configuration
 * @param milestones the open milestones, empty if Release Drafter is not used
 * @param branches the existing branches
 */
public record Result(
        String repositoryName, boolean releaseDrafterUsed, List<Milestone> milestones, Collection<String> branches) {

    /**
     * Create the result of a repository without Release Drafter: its milestones are irrelevant, so it is always valid.
     *
     * @param repositoryName the repository name
     * @return the result
     */
    public static Result withoutReleaseDrafter(String repositoryName) {
        return new Result(repositoryName, false, List.of(), List.of());
    }

    /**
     * Whether Release Drafter can't clearly assign pull requests to one of the milestones.
     *
     * @return {@code true} if Release Drafter is used, but there is no open milestone or at least one has a conflict
     */
    public boolean hasConflict() {
        return isMilestoneMissing() || milestones.stream().anyMatch(this::isConflicting);
    }

    /**
     * Whether Release Drafter is used, but there is no open milestone to assign pull requests to.
     *
     * @return {@code true} if an open milestone is missing
     */
    public boolean isMilestoneMissing() {
        return releaseDrafterUsed && milestones.isEmpty();
    }

    /**
     * Whether the milestone causes a conflict: there are several open milestones and it either defines no branch
     * or the same branch as another one. A single open milestone never has a conflict.
     *
     * @param milestone a milestone of this repository
     * @return {@code true} if the milestone has a conflict
     */
    public boolean isConflicting(Milestone milestone) {
        if (milestones.size() < 2) {
            return false;
        }
        return milestone.branch() == null
                || milestones.stream()
                                .filter(m -> milestone.branch().equals(m.branch()))
                                .count()
                        > 1;
    }

    /**
     * Whether at least one milestone defines a branch that does not exist.
     *
     * @return {@code true} if at least one milestone is suspicious
     */
    public boolean hasSuspicious() {
        return milestones.stream().anyMatch(this::isSuspicious);
    }

    /**
     * Whether the milestone defines a branch that does not exist in the repository.
     *
     * @param milestone a milestone of this repository
     * @return {@code true} if the branch is defined, but does not exist
     */
    public boolean isSuspicious(Milestone milestone) {
        return milestone.branch() != null && !branches.contains(milestone.branch());
    }
}
