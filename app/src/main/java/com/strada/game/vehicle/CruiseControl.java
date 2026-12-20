package com.strada.game.vehicle;

import static com.strada.game.physics.VehiclePhysics.damp;

import com.strada.game.physics.VehiclePhysics;
import com.strada.game.world.Route;

/**
 * Cruise autopilot (traffic.js cruiseControls/cruisePlan/passCandidate).
 * Plans ten times per second: route-speed ceiling (towns, corner grip),
 * follow a slower car in the cruise lane, or reserve a passing lane and
 * overtake the whole queued group when the road ahead is clear enough.
 * Produces steering/throttle/brake controls written into the shared
 * {@link VehiclePhysics.Controls} when the player autopilot is engaged.
 */
public final class CruiseControl {
    private CruiseControl() {}

    private static final double MIN_LANE = 1.866;

    private static double speedForRoute(double d, int start, int step, int end, double grip, double ceiling) {
        double target = ceiling;
        for (int i = start; i <= end; i += step) {
            double k = Math.abs(Route.curve(d + i));
            if (k > .0011) target = Math.min(target, Math.sqrt(grip / k + Math.max(0, i - 18) * 9.94));
        }
        return target;
    }

    private static TrafficSystem.Car passCandidate(VehicleState s, TrafficSystem.Car blocked, double grip) {
        // If two cars are already queued, reserve the entire group instead
        // of merging into their braking gap. Reject groups without an exit.
        TrafficSystem.Car leader = blocked;
        int count = 1;
        for (;;) {
            TrafficSystem.Car next = null;
            for (TrafficSystem.Car t : s.cruiseCars) {
                if (t.oncoming || t == leader || t.d <= leader.d) continue;
                if (next == null || t.d < next.d) next = t;
            }
            if (next == null || next.d - leader.d > 82) break;
            if (++count > 3 || next.d - s.d > 91) return null;
            leader = next;
        }
        double pace = 32.4;
        for (int i = 0; i < 304; i += 12) {
            pace = Math.min(pace, Math.sqrt(grip / Math.max(.001, Math.abs(Route.curve(s.d + i)))));
        }
        double gain = pace - Math.min(leader.speed, 15.62);
        double duration = (leader.d - s.d + 22) / Math.max(1, gain) + 3.71;
        double free = duration * 54.2 + 43;
        if (gain < 6.4 || free > 766 || s.l < 1.3) return null;
        if (Route.ranges(s.d, Route.TOWNS, 252) != null && !blocked.wrecked) return null;
        for (TrafficSystem.Car t : s.cruiseCars) {
            if (t.oncoming || t == blocked) continue;
            double gap = t.d - s.d;
            if (gap > -15 && gap < free) return null;
        }
        return leader;
    }

    private static void cruisePlan(VehicleState s) {
        double target = Route.ranges(s.d, Route.TOWNS, 55) != null ? 18.9 : 33.92;
        double limit = 8.36 * s.car().grip;
        target = speedForRoute(s.d, 1, 7, 143, limit, target);
        TrafficSystem.Car blocked = null;
        for (TrafficSystem.Car car : s.cruiseCars) {
            double gap = car.d - s.d;
            if (gap > 0 && gap < 88 && Math.abs(car.l - MIN_LANE) < 2.36 && (!car.oncoming || car.wrecked)) {
                if (blocked == null || gap < blocked.d - s.d) blocked = car;
            }
        }
        // Reserve enough clear road for the outbound lane change, the entire
        // pass and the return to the right. A stopped car can be passed slowly.
        if (s.passing != null) {
            if (s.passing.d < s.d - 17.4) s.passing = null;
        } else if (blocked != null && blocked.d - s.d < 39
                && (blocked.wrecked || s.vel > 14 && s.d < Route.LENGTH - 410)) {
            s.passing = passCandidate(s, blocked, limit);
        }
        if (blocked != null && (s.passing == null || s.l > -.74)) {
            double gap = blocked.d - s.d;
            double margin = s.passing != null ? (blocked.wrecked ? 7.2 : 11.2) : 17.2;
            target = Math.min(target, Math.max(0, blocked.speed + (gap - margin) * .536));
            target = Math.min(target, Math.sqrt(Math.max(0, (gap - 8) * 12 + blocked.speed * blocked.speed)));
        }
        s.cruiseTarget = target;
    }

    /** Writes this step's cruise controls into {@code out}. */
    public static void apply(VehicleState s, TrafficSystem.Car[] cars, double dt, VehiclePhysics.Controls out) {
        s.cruiseCars = cars;
        if (s.time >= s.nextPlan) {
            cruisePlan(s);
            s.nextPlan = s.time + .112;
        }
        s.cruiseLane = damp(s.cruiseLane, s.passing != null ? -1.881 : 1.886, 2.27, dt);
        double deficit = s.cruiseTarget - s.vel;
        double correction = Route.clamp((s.cruiseLane - s.l) * .466 - s.lat * .108, -.963, .963);
        // A stationary obstacle needs a true stop while the passing lane is busy.
        if (s.cruiseTarget < .38 && s.vel < .85) {
            out.set(0, .32, correction, 0);
            return;
        }
        out.set(Route.clamp(.24 + deficit * .361, 0, 1), Route.clamp(-deficit * .178, 0, .436), correction, 0);
    }
}
