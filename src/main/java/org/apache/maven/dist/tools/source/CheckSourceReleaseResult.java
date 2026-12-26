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
package org.apache.maven.dist.tools.source;

import java.util.Collections;
import java.util.List;

import org.apache.maven.dist.tools.AbstractCheckResult;
import org.apache.maven.dist.tools.ConfigurationLineInfo;

class CheckSourceReleaseResult extends AbstractCheckResult {

    List<String> central;
    List<String> dist;
    List<String> svnDist;
    List<String> distOlder = Collections.emptyList();
    String distOlderFailure;

    CheckSourceReleaseResult(ConfigurationLineInfo r, String version) {
        super(r, version);
    }

    void setMissingDistSourceRelease(List<String> checkRepos) {
        dist = checkRepos;
    }

    void setMissingSvnDistSourceRelease(List<String> checkRepos) {
        svnDist = checkRepos;
    }

    void setMissingCentralSourceRelease(List<String> checkRepos) {
        central = checkRepos;
    }

    void setDistOlderSourceRelease(List<String> checkRepos) {
        distOlder = checkRepos;
    }

    void setDistOlderFailure(String failure) {
        distOlderFailure = failure;
    }
}
