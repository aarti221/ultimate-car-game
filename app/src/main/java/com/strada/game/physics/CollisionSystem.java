package com.strada.game.physics;

import com.strada.game.engine.Incident;
import com.strada.game.vehicle.VehicleData;
import com.strada.game.vehicle.VehicleDamage;
import com.strada.game.vehicle.VehicleState;
import com.strada.game.world.Route;

/**
 * Contact handling. The original uses a full separating-axis solver for
 * car-to-car and car-to-rail contacts (contact.js). This class currently
 * implements the road-corridor barrier limit, which keeps the car between the
 * guard rails with a damped impulse and feeds the scrape/damage channels.
 */
public final class CollisionSystem {
    private CollisionSystem() {}

    /** Half-width of the drivable corridor to the rail centre line. */
    private static final double HALF_WIDTH_SLACK = .02;

    public static void barrierContact(VehicleState s) {
        double edge = VehicleData.LINEUP[s.carId].edge;
        double limit = Route.RAIL - edge + HALF_WIDTH_SLACK;
        double side = Math.signum(s.l);
        if (Math.abs(s.l) <= limit) return;

        double overshoot = Math.abs(s.l) - limit;
        s.l = side * limit;
        double closing = s.lat * side;
        if (closing > 0) {
            // Damped rail impulse: kill most of the lateral velocity and
            // transfer the rest into a small yaw disturbance.
            s.lat -= closing * 1.42;
            s.sideVel -= closing * 1.18 * Math.cos(s.yaw);
            s.rot += side * Math.min(1.1, closing * .07);
            s.scrape = Math.min(1, Math.max(s.scrape, closing * .16 + overshoot * .4));
            s.damage = Math.min(1, Math.max(s.damage, closing * .045));
            s.bodyWear = Math.min(1, s.bodyWear + closing * .004);
            s.hitTimer = Math.max(s.hitTimer, .2);
            // Critical rail hits (deltaV >= 15) wreck the car: time dilation
            // and the impact camera engage in free drive; race/trial charge
            // the original 8 s critical / 1 s barrier penalty (P14).
            boolean critical = closing >= 15 && !s.wrecked;
            boolean racing = "race".equals(s.mode) || "trial".equals(s.mode);
            if (critical) {
                s.wrecked = true;
                s.wreckTime = 0;
                s.incident = Incident.capture(s.l, s.yaw, side * edge, 0,
                        "drive".equals(s.mode), racing, false, true);
                VehicleDamage.impact(s, closing, -1);
            }
            if (racing && closing >= 1 && !s.wrecked || racing && critical) {
                s.penalty += critical ? 8 : 1;
            }
            if (s.event != null && closing > 1.6) {
                s.event.on("barrier", new double[]{closing, side, s.d, s.l});
            }
        }
        s.vel *= (1 - Math.min(.35, overshoot * .2));
    }
}
