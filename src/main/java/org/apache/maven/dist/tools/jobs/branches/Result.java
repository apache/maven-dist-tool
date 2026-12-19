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
package org.apache.maven.dist.tools.jobs.branches;

import java.util.ArrayList;
import java.util.Collection;

/**
 * Represent build result of a Jenkins job for a Git master branch.
 *
 * @author Robert Scholte
 */
public class Result {
    private final String repositoryName;

    private final String buildUrl;

    private String masterBranchName;
    private int masterBranchesGit;
    private int masterBranchesJenkins;

    private Collection<String> dependabotBranchesGit;
    private Collection<String> dependabotBranchesJenkins;
    private Collection<String> dependabotBranchesClosed = new ArrayList<>();

    private boolean openPrChecked;
    private Collection<String> openPrBranchesGit = new ArrayList<>();
    private Collection<String> openPrBranchesJenkins = new ArrayList<>();

    private Collection<String> restGit;
    private Collection<String> restJenkins;

    /**
     * <p>Constructor for Result.</p>
     *
     * @param repositoryName a {@link java.lang.String} object
     * @param buildUrl a {@link java.lang.String} object
     */
    public Result(String repositoryName, String buildUrl) {
        this.repositoryName = repositoryName;
        this.buildUrl = buildUrl;
    }

    /**
     * Name of the main branch of the repository ({@code master} or {@code main}).
     *
     * @return the branch name, or {@code null} if the repository has neither of them
     */
    public String getMasterBranchName() {
        return masterBranchName;
    }

    /**
     * <p>Setter for the field <code>masterBranchName</code>.</p>
     *
     * @param masterBranchName the name of the main branch ({@code master} or {@code main})
     */
    public void setMasterBranchName(String masterBranchName) {
        this.masterBranchName = masterBranchName;
    }

    /**
     * <p>Getter for the field <code>masterBranchesGit</code>.</p>
     *
     * @return a int
     */
    public int getMasterBranchesGit() {
        return masterBranchesGit;
    }

    /**
     * <p>Setter for the field <code>masterBranchesGit</code>.</p>
     *
     * @param masterBranches a int
     */
    public void setMasterBranchesGit(int masterBranches) {
        this.masterBranchesGit = masterBranches;
    }

    /**
     * <p>Getter for the field <code>masterBranchesJenkins</code>.</p>
     *
     * @return a int
     */
    public int getMasterBranchesJenkins() {
        return masterBranchesJenkins;
    }

    /**
     * <p>Setter for the field <code>masterBranchesJenkins</code>.</p>
     *
     * @param masterBranchesJenkins a int
     */
    public void setMasterBranchesJenkins(int masterBranchesJenkins) {
        this.masterBranchesJenkins = masterBranchesJenkins;
    }

    /**
     * <p>Getter for the field <code>dependabotBranchesGit</code>.</p>
     *
     * @return a {@link java.util.Collection} object
     */
    public Collection<String> getDependabotBranchesGit() {
        return dependabotBranchesGit;
    }

    /**
     * <p>Setter for the field <code>dependabotBranchesGit</code>.</p>
     *
     * @param dependabotBranches a {@link java.util.Collection} object
     */
    public void setDependabotBranchesGit(Collection<String> dependabotBranches) {
        this.dependabotBranchesGit = dependabotBranches;
    }

    /**
     * <p>Getter for the field <code>dependabotBranchesJenkins</code>.</p>
     *
     * @return a {@link java.util.Collection} object
     */
    public Collection<String> getDependabotBranchesJenkins() {
        return dependabotBranchesJenkins;
    }

    /**
     * <p>Setter for the field <code>dependabotBranchesJenkins</code>.</p>
     *
     * @param dependabotBranchesJenkins a {@link java.util.Collection} object
     */
    public void setDependabotBranchesJenkins(Collection<String> dependabotBranchesJenkins) {
        this.dependabotBranchesJenkins = dependabotBranchesJenkins;
    }

    /**
     * <p>Getter for the field <code>restGit</code>.</p>
     *
     * @return a {@link java.util.Collection} object
     */
    public Collection<String> getRestGit() {
        return restGit;
    }

    /**
     * <p>Setter for the field <code>restGit</code>.</p>
     *
     * @param rest a {@link java.util.Collection} object
     */
    public void setRestGit(Collection<String> rest) {
        this.restGit = rest;
    }

    /**
     * <p>Getter for the field <code>restJenkins</code>.</p>
     *
     * @return a {@link java.util.Collection} object
     */
    public Collection<String> getRestJenkins() {
        return restJenkins;
    }

    /**
     * <p>Setter for the field <code>restJenkins</code>.</p>
     *
     * @param restJenkins a {@link java.util.Collection} object
     */
    public void setRestJenkins(Collection<String> restJenkins) {
        this.restJenkins = restJenkins;
    }

    /**
     * <p>Getter for the field <code>repositoryName</code>.</p>
     *
     * @return a {@link java.lang.String} object
     */
    public String getRepositoryName() {
        return repositoryName;
    }

    /**
     * <p>Getter for the field <code>buildUrl</code>.</p>
     *
     * @return a {@link java.lang.String} object
     */
    public String getBuildUrl() {
        return buildUrl;
    }

    /**
     * Dependabot branches whose pull request was closed or merged, but the branch was not deleted.
     *
     * @return a {@link java.util.Collection} object
     */
    public Collection<String> getDependabotBranchesClosed() {
        return dependabotBranchesClosed;
    }

    /**
     * <p>Setter for the field <code>dependabotBranchesClosed</code>.</p>
     *
     * @param dependabotBranchesClosed a {@link java.util.Collection} object
     */
    public void setDependabotBranchesClosed(Collection<String> dependabotBranchesClosed) {
        this.dependabotBranchesClosed = dependabotBranchesClosed;
    }

    /**
     * Whether the open pull requests of the repository could be read from GitHub.
     *
     * @return {@code true} if the open pull requests could be read
     */
    public boolean isOpenPrChecked() {
        return openPrChecked;
    }

    /**
     * <p>Setter for the field <code>openPrChecked</code>.</p>
     *
     * @param openPrChecked whether the open pull requests could be read
     */
    public void setOpenPrChecked(boolean openPrChecked) {
        this.openPrChecked = openPrChecked;
    }

    /**
     * Branches with an open pull request.
     *
     * @return a {@link java.util.Collection} object
     */
    public Collection<String> getOpenPrBranchesGit() {
        return openPrBranchesGit;
    }

    /**
     * <p>Setter for the field <code>openPrBranchesGit</code>.</p>
     *
     * @param openPrBranchesGit a {@link java.util.Collection} object
     */
    public void setOpenPrBranchesGit(Collection<String> openPrBranchesGit) {
        this.openPrBranchesGit = openPrBranchesGit;
    }

    /**
     * Branches with an open pull request that have a Jenkins job.
     *
     * @return a {@link java.util.Collection} object
     */
    public Collection<String> getOpenPrBranchesJenkins() {
        return openPrBranchesJenkins;
    }

    /**
     * <p>Setter for the field <code>openPrBranchesJenkins</code>.</p>
     *
     * @param openPrBranchesJenkins a {@link java.util.Collection} object
     */
    public void setOpenPrBranchesJenkins(Collection<String> openPrBranchesJenkins) {
        this.openPrBranchesJenkins = openPrBranchesJenkins;
    }

    /**
     * <p>getTotalGit.</p>
     *
     * @return a int
     */
    public final int getTotalGit() {
        return masterBranchesGit + dependabotBranchesGit.size() + openPrBranchesGit.size() + restGit.size();
    }

    /**
     * <p>getTotalJenkins.</p>
     *
     * @return a int
     */
    public final int getTotalJenkins() {
        return masterBranchesJenkins
                + dependabotBranchesJenkins.size()
                + openPrBranchesJenkins.size()
                + restJenkins.size();
    }
}
