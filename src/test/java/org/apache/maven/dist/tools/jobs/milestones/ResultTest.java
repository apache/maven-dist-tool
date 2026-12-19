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

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResultTest {

    private static Result result(String... descriptions) {
        return new Result(
                "repo",
                true,
                Arrays.stream(descriptions)
                        .map(d -> Milestone.of("title", "url", d))
                        .toList(),
                List.of("master", "3.x"));
    }

    private static List<Boolean> conflicts(String... descriptions) {
        Result result = result(descriptions);
        List<Boolean> conflicts =
                result.milestones().stream().map(result::isConflicting).toList();
        assertEquals(conflicts.contains(true), result.hasConflict());
        return conflicts;
    }

    @Test
    void readsBranchFromDescription() {
        assertEquals("master", Milestone.of("t", "u", "branch: master").branch());
        assertEquals(
                "a-1.x",
                Milestone.of("t", "u", "Some text\r\nbranch: a-1.x\r\nmore").branch());
        assertNull(Milestone.of("t", "u", "Release for Maven 4").branch());
        assertNull(Milestone.of("t", "u", "branch:\nother").branch());
        assertNull(Milestone.of("t", "u", "").branch());
        assertNull(Milestone.of("t", "u", null).branch());
    }

    @Test
    void withoutReleaseDrafterIsValid() {
        Result result = Result.withoutReleaseDrafter("repo");
        assertFalse(result.releaseDrafterUsed());
        assertFalse(result.isMilestoneMissing());
        assertFalse(result.hasConflict());
        assertFalse(result.hasSuspicious());
    }

    @Test
    void noMilestoneIsConflict() {
        assertTrue(result().isMilestoneMissing());
        assertTrue(result().hasConflict());
    }

    @Test
    void singleMilestoneIsValid() {
        assertEquals(List.of(false), conflicts("branch: master"));
        assertEquals(List.of(false), conflicts(""));
    }

    @Test
    void differentBranchesAreValid() {
        assertEquals(List.of(false, false), conflicts("branch: master", "branch: 3.x"));
    }

    @Test
    void missingBranchIsConflict() {
        assertEquals(List.of(false, true), conflicts("branch: master", ""));
        assertEquals(List.of(true, true), conflicts("", null));
    }

    @Test
    void duplicateBranchIsConflict() {
        assertEquals(List.of(true, false, true), conflicts("branch: master", "branch: 3.x", "branch: master"));
    }

    @Test
    void existingOrMissingBranchIsNotSuspicious() {
        assertFalse(result().hasSuspicious());
        assertFalse(result("branch: master", "branch: 3.x", "").hasSuspicious());
    }

    @Test
    void unknownBranchIsSuspicious() {
        Result result = result("branch: master", "branch: NYD");
        assertTrue(result.hasSuspicious());
        assertFalse(result.isSuspicious(result.milestones().get(0)));
        assertTrue(result.isSuspicious(result.milestones().get(1)));
        assertFalse(result.hasConflict());
        assertTrue(result("branch: NYD").hasSuspicious());
    }
}
