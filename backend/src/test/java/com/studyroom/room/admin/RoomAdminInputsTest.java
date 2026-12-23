package com.studyroom.room.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.studyroom.room.Room;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RoomAdminInputsTest {
    private final RoomAdminInputs inputs = new RoomAdminInputs();

    @Test void createsRoomWithTrimmedNameAndOptionalDescription() {
        var room = inputs.create(Map.of("name", "\u3000Study A\u00a0", "location", " 2층 ", "capacity", 6, "status", "ACTIVE"));
        assertThat(room.name()).isEqualTo("Study A");
        assertThat(room.location()).isEqualTo(" 2층 ");
        assertThat(room.capacity()).isEqualTo(6);
        assertThat(room.status()).isEqualTo(Room.Status.ACTIVE);
        assertThat(room.description()).isNull();
    }

    @Test void preservesDescriptionAndCountsUnicodeCodePoints() {
        var room = inputs.create(Map.of("name", "😀".repeat(50), "location", "층", "capacity", 100,
                "description", "  설명  ", "status", "INACTIVE"));
        assertThat(room.name()).hasSize(100);
        assertThat(room.description()).isEqualTo("  설명  ");
        assertThat(room.status()).isEqualTo(Room.Status.INACTIVE);
    }

    @Test void distinguishesMissingDescriptionFromExplicitNullInPatch() {
        var absent = inputs.patch(Map.of("capacity", 3));
        assertThat(absent.description().present()).isFalse();
        assertThat(absent.capacity().value()).isEqualTo(3);
        var payload = new HashMap<String, Object>();
        payload.put("description", null);
        var clearing = inputs.patch(payload);
        assertThat(clearing.description().present()).isTrue();
        assertThat(clearing.description().value()).isNull();
    }

    @Test void rejectsEmptyUnknownAndNullRequiredFields() {
        assertInvalid(() -> inputs.patch(Map.of()));
        assertInvalid(() -> inputs.patch(Map.of("status", "ACTIVE")));
        var payload = new HashMap<String, Object>();
        payload.put("name", null);
        assertInvalid(() -> inputs.patch(payload));
        assertInvalid(() -> inputs.create(Map.of("name", "A", "location", "1층", "capacity", 2)));
        assertInvalid(() -> inputs.create(Map.of("name", "A", "location", "1층", "capacity", 2,
                "status", "ACTIVE", "role", "ADMIN")));
    }

    @Test void enforcesStringLimitsAndExplicitWhitespaceSet() {
        assertInvalid(() -> inputs.patch(Map.of("name", "\u00a0\u3000")));
        assertInvalid(() -> inputs.patch(Map.of("location", "\t\u3000")));
        assertInvalid(() -> inputs.patch(Map.of("name", "😀".repeat(51))));
        assertInvalid(() -> inputs.patch(Map.of("location", "가".repeat(101))));
        assertInvalid(() -> inputs.patch(Map.of("description", "가".repeat(1001))));
        assertThat(inputs.patch(Map.of("name", "\u200B")).name().value()).isEqualTo("\u200B");
    }

    @Test void acceptsOnlyIntegralCapacityBetweenOneAndOneHundred() {
        for (Object value : new Object[]{0, 101, -1, "2", true, 1.5, 4294967297L}) {
            assertInvalid(() -> inputs.patch(Map.of("capacity", value)));
        }
        assertThat(inputs.patch(Map.of("capacity", 1)).capacity().value()).isEqualTo(1);
        assertThat(inputs.patch(Map.of("capacity", 100)).capacity().value()).isEqualTo(100);
    }

    @Test void statusRequestIsSeparateAndRequiresAnExactKnownStatus() {
        assertThat(inputs.status(Map.of("status", "INACTIVE"))).isEqualTo(Room.Status.INACTIVE);
        assertInvalid(() -> inputs.status(Map.of("status", "inactive")));
        assertInvalid(() -> inputs.status(Map.of("status", "ACTIVE", "name", "A")));
        assertInvalid(() -> inputs.status(Map.of()));
    }

    private static void assertInvalid(Runnable request) {
        assertThatThrownBy(request::run).isInstanceOf(RoomAdminInputException.class);
    }
}
