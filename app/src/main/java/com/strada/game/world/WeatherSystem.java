package com.strada.game.world;

import static com.strada.game.world.Route.smooth;

/**
 * Weather as a function of distance along the route, ported from
 * {@code src/climate.js}. The same front governs rain, cloud cover, wetness
 * and therefore tyre grip.
 */
public final class WeatherSystem {
    public static final String[] NAMES = {"Changing", "After rain", "Rain", "Dry"};

    public double wetness = 1, rain = 0, cover = 0;
    public int mode = 0;

    private static double front(double x, double a, double b, double c, double d) {
        return smooth(a, b, x) * (1 - smooth(c, d, x));
    }

    public void climate(int mode, double d) {
        this.mode = mode;
        double rain = 0, cover = 0, damp = 1;
        if (mode == 0) {
            rain = .867 * front(d, 4440, 4690, 4970, 5310)
                 + .56 * front(d, 5760, 6010, 6510, 6900)
                 + front(d, 12370, 12910, 13725, 14310)
                 + .39 * front(d, 18510, 18780, 19150, 19660);
            cover = .912 * front(d, 4110, 4700, 5150, 5790)
                  + .665 * front(d, 5530, 5950, 6570, 7380)
                  + .966 * front(d, 11580, 12870, 13750, 14920)
                  + .475 * front(d, 18020, 18610, 19130, 19890);
            damp = 1 - .725 * front(d, 7800, 9250, 11450, 12520)
                     - .822 * front(d, 14370, 16600, 17900, 18670);
        } else if (mode == 2) {
            rain = 1;
            cover = .974;
        } else if (mode == 3) {
            damp = 0;
        }
        wetness = damp;
        this.rain = rain * (1 - Route.tunnelShade(d));
        this.cover = cover;
    }
}
