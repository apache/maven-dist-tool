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
package org.apache.maven.dist.tools.pgp;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CheckPgpKeysReportTest {

    private static final String BLOCK =
            "-----BEGIN PGP PUBLIC KEY BLOCK-----\n\nabc=\n-----END PGP PUBLIC KEY BLOCK-----\n\n";

    private static final String KEY_1 =
            "pub   rsa4096 2020-01-01 [SC]\n      AAAA\nuid           [ultimate] One <one@apache.org>";

    private static final String KEY_2 =
            "pub   rsa4096 2025-03-01 [SC]\n      BBBB\nuid        [ ultimativ ] Two <two@apache.org>";

    private static final String DETAILS =
            "\nsig 3        AAAA 2020-01-01  [self-signature]\nuid           Other\nsub   rsa4096\n\n";

    private static List<String> read(String keys) {
        List<String> entries = new ArrayList<>();
        new CheckPgpKeysReport.KeysIterator("How to edit\n---\n\n" + keys).forEachRemaining(entries::add);
        return entries;
    }

    @Test
    void showsKeyUpToFirstUid() {
        assertEquals(List.of(KEY_1, KEY_2), read(KEY_1 + DETAILS + BLOCK + KEY_2 + DETAILS + BLOCK));
    }

    @Test
    void showsAllKeysBeforeBlock() {
        assertEquals(List.of(KEY_1 + "\n\n" + KEY_2), read(KEY_1 + DETAILS + KEY_2 + DETAILS + BLOCK));
    }

    @Test
    void showsOldFormatWithoutUid() {
        String key = "pub  1024D/CCCC 2005-09-19 Three <three@apache.org>\nsub  2048g/DDDD 2005-09-19";
        assertEquals(List.of(key), read(key + "\n" + BLOCK));
    }

    @Test
    void marksBlockWithoutDescription() {
        assertEquals(
                List.of(KEY_1, CheckPgpKeysReport.KeysIterator.NO_DESCRIPTION), read(KEY_1 + DETAILS + BLOCK + BLOCK));
    }
}
