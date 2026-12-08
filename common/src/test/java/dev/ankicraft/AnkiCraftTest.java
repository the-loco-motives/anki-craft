package dev.ankicraft;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class AnkiCraftTest {
    @Test
    void modIdMatchesLoaderMetadata() {
        assertEquals("ankicraft", AnkiCraft.MOD_ID);
    }
}
