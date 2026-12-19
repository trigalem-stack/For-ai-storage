package ru.astrum.skysword;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MovementPredictionTest {
    private static final double EPSILON = 1.0E-9;

    @Test
    void usesYawForForwardInput() {
        MovementPrediction.Forecast north = predict(0.0f, true, false, false, false, false, false, 200);
        MovementPrediction.Forecast west = predict(90.0f, true, false, false, false, false, false, 200);

        assertEquals(0.0, north.velocityX(), EPSILON);
        assertTrue(north.velocityZ() > 0.0);
        assertTrue(west.velocityX() < 0.0);
        assertEquals(0.0, west.velocityZ(), EPSILON);
    }

    @Test
    void usesStrafeAndNormalizesDiagonalInput() {
        MovementPrediction.Forecast right = predict(0.0f, false, false, false, true, false, false, 200);
        MovementPrediction.Forecast diagonal = predict(0.0f, true, false, false, true, false, false, 200);

        assertTrue(right.velocityX() < 0.0);
        assertEquals(0.0, right.velocityZ(), EPSILON);
        assertEquals(Math.hypot(right.velocityX(), right.velocityZ()),
            Math.hypot(diagonal.velocityX(), diagonal.velocityZ()), EPSILON);
    }

    @Test
    void usesSprintAndSneakSpeedFromCurrentInput() {
        MovementPrediction.Forecast walking = predict(0.0f, true, false, false, false, false, false, 200);
        MovementPrediction.Forecast sprinting = predict(0.0f, true, false, false, false, true, false, 200);
        MovementPrediction.Forecast sneaking = predict(0.0f, true, false, false, false, false, true, 200);

        assertTrue(sprinting.velocityZ() > walking.velocityZ());
        assertTrue(walking.velocityZ() > sneaking.velocityZ());
    }

    @Test
    void blendsLastMovementWhenNoKeyIsPressed() {
        MovementPrediction.Forecast forecast = MovementPrediction.predict(
            0.0f, 0.2, -0.1, 0.1, 0.0,
            false, false, false, false, false, false, 200
        );

        assertEquals(0.16, forecast.velocityX(), EPSILON);
        assertEquals(-0.06, forecast.velocityZ(), EPSILON);
        assertFalse(forecast.hasDirectionalInput());
    }

    @Test
    void providesLatencyLeadForTwoHundredMilliseconds() {
        MovementPrediction.Forecast at200ms = predict(0.0f, true, false, false, false, false, false, 200);
        MovementPrediction.Forecast atMaxPing = predict(0.0f, true, false, false, false, false, false, 10_000);

        assertEquals(9, at200ms.leadTicks());
        assertEquals(18, atMaxPing.leadTicks());
        assertTrue(at200ms.hasDirectionalInput());
    }

    @Test
    void predictsJumpArcWithGravityAndAirResistance() {
        assertEquals(65.2492, MovementPrediction.predictFeetY(64.0, 0.42, 5), 0.001);
        assertEquals(63.6765, MovementPrediction.predictFeetY(64.0, 0.42, 12), 0.001);
    }

    @Test
    void keepsPredictedPlatformAtPlayerLevelOrAtMostTwoBlocksBelow() {
        assertEquals(63, MovementPrediction.platformY(64.0, 63, -64, 320));
        assertEquals(63, MovementPrediction.platformY(70.5, 63, -64, 320));
        assertEquals(61, MovementPrediction.platformY(59.0, 63, -64, 320));
        assertEquals(61, MovementPrediction.platformY(62.5, 63, -64, 320));
        assertEquals(-64, MovementPrediction.platformY(-100.0, -64, -64, 320));
    }

    private static MovementPrediction.Forecast predict(
        float yaw,
        boolean forward,
        boolean backward,
        boolean left,
        boolean right,
        boolean sprinting,
        boolean sneaking,
        int ping
    ) {
        return MovementPrediction.predict(
            yaw, 0.0, 0.0, 0.0, 0.0,
            forward, backward, left, right, sprinting, sneaking, ping
        );
    }
}
