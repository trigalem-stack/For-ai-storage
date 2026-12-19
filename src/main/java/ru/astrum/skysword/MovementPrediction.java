package ru.astrum.skysword;

/**
 * Predicts the next horizontal movement segment using server-observed motion,
 * the player's current yaw, Paper's last received movement keys, and ping.
 * All distances and velocities are in Minecraft blocks and blocks per tick.
 */
public final class MovementPrediction {
    private static final double NORMAL_SPEED = 0.10;
    private static final double SPRINT_SPEED = 0.13;
    private static final double SNEAK_SPEED = 0.035;
    private static final int MAX_LEAD_TICKS = 18;

    private MovementPrediction() {
    }

    public static Forecast predict(
        float yawDegrees,
        double observedX,
        double observedZ,
        double serverVelocityX,
        double serverVelocityZ,
        boolean forward,
        boolean backward,
        boolean left,
        boolean right,
        boolean sprinting,
        boolean sneaking,
        int pingMillis
    ) {
        int ping = Math.max(0, pingMillis);
        int forwardAxis = (forward ? 1 : 0) - (backward ? 1 : 0);
        int strafeAxis = (right ? 1 : 0) - (left ? 1 : 0);
        boolean hasInput = forwardAxis != 0 || strafeAxis != 0;

        double wishX = 0.0;
        double wishZ = 0.0;
        if (hasInput) {
            double yaw = Math.toRadians(yawDegrees);
            double forwardX = -Math.sin(yaw);
            double forwardZ = Math.cos(yaw);
            double rightX = -Math.cos(yaw);
            double rightZ = -Math.sin(yaw);
            wishX = forwardX * forwardAxis + rightX * strafeAxis;
            wishZ = forwardZ * forwardAxis + rightZ * strafeAxis;
            double wishLength = Math.hypot(wishX, wishZ);
            if (wishLength > 1.0) {
                wishX /= wishLength;
                wishZ /= wishLength;
            }
        }

        double measuredX = finite(observedX) * 0.60 + finite(serverVelocityX) * 0.40;
        double measuredZ = finite(observedZ) * 0.60 + finite(serverVelocityZ) * 0.40;
        double predictedX;
        double predictedZ;
        if (hasInput) {
            double speed = sneaking ? SNEAK_SPEED : (sprinting ? SPRINT_SPEED : NORMAL_SPEED);
            // At 200 ms, favor the latest received controls enough to begin
            // forecasting a turn before several more stale position packets arrive.
            double inputWeight = Math.min(0.82, 0.52 + ping / 1000.0);
            predictedX = measuredX * (1.0 - inputWeight) + wishX * speed * inputWeight;
            predictedZ = measuredZ * (1.0 - inputWeight) + wishZ * speed * inputWeight;
        } else {
            predictedX = measuredX;
            predictedZ = measuredZ;
        }

        int leadTicks = Math.min(MAX_LEAD_TICKS, Math.max(4, 4 + (ping + 39) / 40));
        return new Forecast(predictedX, predictedZ, leadTicks, hasInput);
    }

    /** Predicts vertical motion with Minecraft's approximate gravity and drag per tick. */
    public static double predictFeetY(double feetY, double velocityY, int ticks) {
        if (!Double.isFinite(feetY) || !Double.isFinite(velocityY)) {
            return finite(feetY);
        }
        double y = feetY;
        double velocity = velocityY;
        for (int tick = 0; tick < Math.max(0, ticks); tick++) {
            y += velocity;
            velocity = (velocity - 0.08) * 0.98;
        }
        return y;
    }

    /**
     * Chooses the predicted landing block, but never puts a platform above the
     * player's current support plane or more than two blocks below it.
     */
    public static int platformY(double predictedFeetY, int currentSupportY, int minY, int maxY) {
        int candidate = (int) Math.floor(predictedFeetY) - 1;
        candidate = Math.max(currentSupportY - 2, Math.min(currentSupportY, candidate));
        return Math.max(minY, Math.min(maxY, candidate));
    }

    private static double finite(double value) {
        return Double.isFinite(value) ? value : 0.0;
    }

    public record Forecast(double velocityX, double velocityZ, int leadTicks, boolean hasDirectionalInput) {
    }
}
