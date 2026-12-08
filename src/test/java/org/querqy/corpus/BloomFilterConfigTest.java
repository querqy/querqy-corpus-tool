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
