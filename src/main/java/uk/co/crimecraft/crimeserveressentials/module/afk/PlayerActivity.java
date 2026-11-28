package uk.co.crimecraft.crimeserveressentials.module.afk;

/** Position packets also report gravity/knockback. Only unforced horizontal motion or jumping counts. */
public final class PlayerActivity {
    private PlayerActivity() {}
    public static boolean movement(double dx, double dy, double dz, double velocityX, double velocityZ,
                                   boolean passenger, boolean hurt, boolean onGround, boolean packetOnGround) {
        if (passenger || hurt || velocityX * velocityX + velocityZ * velocityZ > 1.0E-6) return false;
        return dx * dx + dz * dz > 1.0E-6 || (onGround && !packetOnGround && dy > 1.0E-3);
    }
    public static boolean looking(float yaw, float pitch, float newYaw, float newPitch) {
        return Float.isFinite(newYaw) && Float.isFinite(newPitch)
                && (Math.abs(Math.IEEEremainder(newYaw - yaw, 360)) > 1.0E-3 || Math.abs(newPitch - pitch) > 1.0E-3);
    }
}
