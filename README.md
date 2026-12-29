<!---
 Licensed to the Apache Software Foundation (ASF) under one or more
 contributor license agreements.  See the NOTICE file distributed with
 this work for additional information regarding copyright ownership.
 The ASF licenses this file to You under the Apache License, Version 2.0
 (the "License"); you may not use this file except in compliance with
 the License.  You may obtain a copy of the License at

      http://www.apache.org/licenses/LICENSE-2.0

 Unless required by applicable law or agreed to in writing, software
 distributed under the License is distributed on an "AS IS" BASIS,
 WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 See the License for the specific language governing permissions and
 limitations under the License.
-->

Apache [Maven Distribution Tool][report]
============

[![Apache License, Version 2.0, January 2004](https://img.shields.io/github/license/apache/maven.svg?label=License)][license]
[![Jenkins Status](https://img.shields.io/jenkins/s/https/ci-maven.apache.org/job/Maven/job/maven-box/job/maven-dist-tool/job/master.svg)][build]


Maven Distribution Tool is a tool executed daily on Maven CI server to produce [a report][report]
of the different checks done on our releases.

Quick Build
-------
```
mvn verify site
```

Configuration
-------

### API_TOKEN (currently disabled, see [#289](https://github.com/apache/maven-dist-tool/issues/289))

The `API_TOKEN` environment variable is needed by the two Jenkins reports (`list-master-jobs` and
`list-branches`), since `ci-maven.apache.org` doesn't allow anonymous access to its JSON API.
It is a Base64-encoded `username:apitoken` string used for HTTP Basic Authentication.

Everything else (gitbox, maven.apache.org, dist/archive.apache.org, lists.apache.org) is read
anonymously. Without the token the two reports skip Jenkins and render a page saying the token is missing.

#### Generating the Token

1. Log in to the [Apache Jenkins instance](https://ci-maven.apache.org/).
2. Click your username in the top-right corner to open your user profile.
3. Navigate to **Security** (or go directly to `https://ci-maven.apache.org/user/<your-username>/security/`).
4. Under **API Token**, click **Add new Token**, give it a name, and click **Generate**.
5. Copy the generated token — it will not be shown again.
6. Press **Save** to store generated token.

To verify the created token got stored correctly, log out and in again and check if the token is listed on the **Security** page.
If the token did not get stored, hit **Terminate all sessions**. This will log you out. Then repeat the steps above.

#### Setting the Environment Variable

Base64-encode your Jenkins username and API token, then export it:

```bash
export API_TOKEN=$(echo -n 'your-username:your-api-token' | base64)
```

You can add this to your shell profile (`~/.bashrc`, `~/.zshrc`, etc.) for persistence.

On Windows, you can use the following CMD command to encode it:  

```
powershell "[convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes(\"your-username:your-api-token\"))"
```

After encoding store it in your environment variables using the following CMD command:

```
setx API_TOKEN your-Base64-encoded-token /m
```

Alternatively, configure the variable through the graphical interface.
Navigate to `Settings` → `System` → `About` → `Advanced system settings` → `Environment Variables`, or search for `Environment Variables` using the Windows search bar.

#### Usage

- **Local build with site reports:** `mvn verify site` — the reports use `API_TOKEN` to fetch data from Jenkins.
- **Integration tests:** `mvn failsafe:integration-test` — the token is passed to the failsafe plugin via the `API_TOKEN` environment variable.
- **CI (Jenkins):** The token is automatically injected via the `withCredentials` binding in the `Jenkinsfile` using the `API_TOKEN` credential ID.

### GITHUB_DISTTOOL_TOKEN

The `GITHUB_DISTTOOL_TOKEN` environment variable is used to read data of every repository from the GitHub API:
the open pull requests for the `list-branches` report (column "Open PR") and the open GitHub milestones for the
`list-milestones` report. Anonymous access is limited to 60 requests per hour, which is not enough for all
repositories.

The token is optional, without it no GitHub API calls are made:

- `list-milestones` only renders a page saying the token is missing.
- `list-branches` is still generated, but "Open PR" shows `?`, branches with an open pull request are counted in
  "Others" and closed Dependabot pull requests are not detected.

Create a [personal access token](https://github.com/settings/tokens): a fine-grained token with
"Public repositories" (read-only) access or a classic token without any scope is sufficient.
Store it like the `API_TOKEN`, for example:

```bash
export GITHUB_DISTTOOL_TOKEN=your-github-token
```

[report]: https://ci-maven.apache.org/job/Maven/job/maven-box/job/maven-dist-tool/job/master/site/
[license]: https://www.apache.org/licenses/LICENSE-2.0
[build]: https://ci-maven.apache.org/job/Maven/job/maven-box/job/maven-dist-tool/job/master

See [AGENTS.md](AGENTS.md) for project-specific regression checks.
