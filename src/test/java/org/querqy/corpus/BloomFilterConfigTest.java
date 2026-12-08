/*
 * SPDX-License-Identifier: Apache-2.0
 *
 * Copyright 2026 Querqy Corpus Tool developers
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.querqy.corpus;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BloomFilterConfigTest {

    @Test
    void derivedBitsArePowersOfTwo() {
        for (final int n : new int[]{1, 10, 47, 59, 299, 445, 5000}) {
            final BloomFilterConfig config = BloomFilterConfig.derive(n, 0.05, 75);
            assertTrue(BloomFilterConfig.isValidBits(config.bits()), "n=" + n + " bits=" + config.bits());
        }
        assertEquals(512, BloomFilterConfig.derive(59, 0.05, 75).bits());
        assertEquals(2048, BloomFilterConfig.derive(299, 0.05, 95).bits());
    }

    @Test
    void validBits() {
        assertTrue(BloomFilterConfig.isValidBits(64));
        assertTrue(BloomFilterConfig.isValidBits(4096));
        assertFalse(BloomFilterConfig.isValidBits(32));
        assertFalse(BloomFilterConfig.isValidBits(320));
        assertFalse(BloomFilterConfig.isValidBits(0));
        assertThrows(IllegalArgumentException.class, () -> new BloomFilter(320, 3));
    }

    @Test
    void filterContainsAddedTermsAndSerialisesToBitsOverFourHexChars() {
        final BloomFilter bloom = new BloomFilter(512, 6);
        bloom.add("kaffee");
        bloom.add("maschine");
        assertTrue(bloom.contains("kaffee"));
        assertTrue(bloom.contains("maschine"));
        assertEquals(128, bloom.toHex().length());
    }
}
