package com.lgw.backend.deploy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class VersionedIdsTest {

    @Test
    void withoutVersionTheIdsArePlainUuids() {
        assertThat(UUID.fromString(VersionedIds.generator("").get())).isNotNull();
        assertThat(UUID.fromString(VersionedIds.generator(null).get())).isNotNull();
    }

    @Test
    void withAVersionTheIdsStartWithIt() {
        Supplier<String> ids = VersionedIds.generator("v202612231530");

        String id = ids.get();

        assertThat(id).startsWith("v202612231530-");
        assertThat(UUID.fromString(id.substring("v202612231530-".length()))).isNotNull();
        assertThat(ids.get()).isNotEqualTo(id);
    }

    @Test
    void aVersionOfAnotherFormIsRefused() {
        assertThatThrownBy(() -> VersionedIds.generator("42")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VersionedIds.generator("v4-2")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VersionedIds.generator("V42")).isInstanceOf(IllegalArgumentException.class);
    }
}
