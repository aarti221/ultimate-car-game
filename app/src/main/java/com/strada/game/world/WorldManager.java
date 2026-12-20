package com.strada.game.world;

import com.strada.game.graphics.ShaderProgram;

/** Owns the streamed world systems and their update/draw order. */
public final class WorldManager {
    public final RoadSystem road = new RoadSystem();
    public final TerrainSystem terrain = new TerrainSystem();
    public final Environment environment = new Environment();
    public final WeatherSystem weather = new WeatherSystem();
    public final RainSystem rain = new RainSystem();
    public final TreeSystem trees = new TreeSystem();
    public final LampSystem lamps = new LampSystem();
    public final BridgeSystem bridges = new BridgeSystem();
    public final TunnelSystem tunnels = new TunnelSystem();
    public final VillageSystem villages = new VillageSystem();
    public final SignSystem signs = new SignSystem();
    public final BasinSystem basin = new BasinSystem();
    public final CrinaleSystem crinale = new CrinaleSystem();
    public final StonesSystem stones = new StonesSystem();
    public final RockSystem rocks = new RockSystem();
    public final IvySystem ivy = new IvySystem();
    public final SprigsSystem sprigs = new SprigsSystem();
    public final SiteSystem sites = new SiteSystem();
    public final ForteSystem forte = new ForteSystem();
    public final StellaSystem stella = new StellaSystem();
    public final CascataSystem cascata = new CascataSystem();
    public final CableSystem cable = new CableSystem();
    public final UnderstorySystem understory = new UnderstorySystem();
    public final CreekSystem creek = new CreekSystem();
    public final LeavesSystem leaves = new LeavesSystem();
    public final ContactTrailsSystem trails = new ContactTrailsSystem();
    public final DebrisSystem debris = new DebrisSystem();
    public final CockpitSystem cockpit = new CockpitSystem();
    public final LampGlassSystem lampGlass = new LampGlassSystem();
    /** Shadow camera matrix + availability, set by the renderer each frame. */
    public float[] lightVP;
    public boolean shadowEnabled;
    /** Elapsed world seconds (waterfall flow, cable-car motion, lamps). */
    public float clock;
    /** Render-target height and projection[5], for the rope's wire width. */
    public int viewportHeight = 720;
    public float proj11 = 1f;
    /** Mirror capture texture/VP set by the renderer each frame (R6). */
    public int mirrorTex;
    public float[] mirrorVP;
    public boolean mirrorReady;

    public void init(android.content.res.AssetManager assets) {
        road.init(assets);
        terrain.init();
        environment.init(assets);
        rain.init();
        trees.init(assets);
        lamps.init();
        bridges.init(assets);
        tunnels.init(assets);
        villages.init(assets);
        signs.init(assets);
        basin.init(assets);
        crinale.init(assets);
        stones.init(assets);
        rocks.init(assets);
        ivy.init(assets);
        sprigs.init(assets);
        sites.init(assets);
        forte.init(assets);
        stella.init(assets);
        cascata.init(assets);
        cable.init(assets);
        understory.init(assets);
        creek.init(assets);
        leaves.init();
        trails.init(assets);
        debris.init();
        cockpit.init(assets);
        lampGlass.init(assets);
    }

    public void update(double playerD, double heading, double vel, double dt) {
        if (dt > 0) clock += dt;
        terrain.update(playerD);
        environment.update(playerD);
        weather.climate(weather.mode, playerD);
        environment.light.apply(playerD / Route.LENGTH, weather.rain, weather.cover,
                Route.tunnelShade(playerD));
        rain.update(playerD, heading, vel, dt, weather.rain);
    }

    /** Backwards-compatible update without rain motion (dt = 0). */
    public void update(double playerD) {
        update(playerD, Route.heading(playerD), 0, 0);
    }

    private void setWorldUniforms(ShaderProgram program, float[] viewProjection, float[] eye) {
        program.setFloat("uUnlit", 0f);
        program.setMatrix4("uMVP", viewProjection);
        program.setVec3("uLightDir", environment.light.sunDir[0], environment.light.sunDir[1], environment.light.sunDir[2]);
        program.setVec3("uSunColor", environment.light.sunColor[0], environment.light.sunColor[1], environment.light.sunColor[2]);
        program.setVec3("uAmbient", environment.light.ambient[0], environment.light.ambient[1], environment.light.ambient[2]);
        program.setVec3("uFogColor", environment.light.fogColor[0], environment.light.fogColor[1], environment.light.fogColor[2]);
        program.setFloat("uFogStart", environment.light.fogStart);
        program.setFloat("uFogEnd", environment.light.fogEnd);
        program.setVec3("uEye", eye[0], eye[1], eye[2]);
        // Only declared by the world fragment shader; ignored elsewhere.
        program.setFloat("uWetness", (float) weather.wetness);
        if (lightVP != null) {
            program.setMatrix4("uLightVP", lightVP);
            program.setInt("uShadowMap", 2);
            program.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        }
    }

    /** Draws merged static scenery (lamps, signs) with the world program. */
    public void drawScenery(ShaderProgram color, float[] viewProjection, float[] eye) {
        color.use();
        setWorldUniforms(color, viewProjection, eye);
        lamps.draw();
    }

    /** Reflective road signage (own program, atlas faces). */
    public void drawSigns(float[] viewProjection, float[] eye, double focusD,
                          float lamps, float damp, double lat, double yaw) {
        double[] pp = Route.roadPoint(focusD, lat, 0);
        float[] playerPos = {(float) pp[0], (float) pp[1], (float) pp[2]};
        double hd = Route.heading(focusD) + yaw;
        float[] playerDir = {(float) Math.sin(hd), 0f, (float) -Math.cos(hd)};
        signs.shadowVP = lightVP;
        signs.shadowEnabled = shadowEnabled;
        signs.draw(viewProjection, eye, environment.light, lamps, damp, playerPos, playerDir);
    }

    /** Instanced detailed trees near + treeline posters to the horizon. */
    public void drawTrees(float[] viewProjection, float[] eye, double focusD) {
        double[] pp = Route.roadPoint(focusD, 0, 0);
        float[] playerPos = {(float) pp[0], (float) pp[1], (float) pp[2]};
        trees.shadowVP = lightVP;
        trees.shadowEnabled = shadowEnabled;
        trees.draw(viewProjection, eye, playerPos, environment.light, focusD,
                clock, (float) weather.wetness);
    }

    public void drawStones(ShaderProgram color, float[] viewProjection, float[] eye, double focusD) {
        color.use();
        setWorldUniforms(color, viewProjection, eye);
        stones.draw(focusD);
    }

    /** Outcrop boulders and scree beds (own cliff material, cast shadows). */
    public void drawRocks(float[] viewProjection, float[] eye, double focusD) {
        rocks.shadowVP = lightVP;
        rocks.shadowEnabled = shadowEnabled;
        rocks.draw(viewProjection, eye, environment.light, focusD, clock,
                (float) weather.wetness, (float) Route.blend(focusD, Route.FORESTS, 76),
                (float) weather.cover);
    }

    /** Ivy and saxifrage pinned to the live rock hosts (own blade material). */
    public void drawIvy(float[] viewProjection, float[] eye, double focusD, boolean orbit) {
        ivy.shadowVP = lightVP;
        ivy.shadowEnabled = shadowEnabled;
        ivy.draw(viewProjection, eye, environment.light, focusD, clock,
                (float) weather.rain, (float) weather.wetness, orbit, rocks);
    }

    /** Branchlets growing from detailed tree sockets (own shoot material). */
    public void drawSprigs(float[] viewProjection, float[] eye, double focusD, boolean orbit) {
        double[] pp = Route.roadPoint(focusD, 0, 0);
        float[] playerPos = {(float) pp[0], (float) pp[1], (float) pp[2]};
        trees.refreshHosts(focusD);
        sprigs.draw(viewProjection, eye, playerPos, environment.light, focusD,
                clock, (float) weather.wetness, trees, orbit);
    }

    /** Opaque waterfall rock face + cable-car line and carriers. */
    public void drawLandmarks(float[] viewProjection, float[] view, float[] eye, double focusD) {
        float dusk = dusk();
        cascata.shadowVP = lightVP;
        cascata.shadowEnabled = shadowEnabled;
        cascata.draw(viewProjection, eye, environment.light, focusD,
                clock, dusk, (float) weather.rain, (float) weather.wetness);
        cable.shadowVP = lightVP;
        cable.shadowEnabled = shadowEnabled;
        cable.draw(viewProjection, eye, environment.light, focusD, clock, dusk);
        sites.shadowVP = lightVP;
        sites.shadowEnabled = shadowEnabled;
        sites.drawPorto(viewProjection, eye, environment.light, focusD, clock,
                dusk, (float) weather.rain);
        sites.drawObservatory(viewProjection, eye, environment.light, focusD, clock,
                dusk, (float) weather.rain);
        forte.shadowVP = lightVP;
        forte.shadowEnabled = shadowEnabled;
        forte.draw(viewProjection, eye, environment.light, focusD, clock, dusk,
                (float) weather.rain);
        stella.shadowVP = lightVP;
        stella.shadowEnabled = shadowEnabled;
        stella.draw(viewProjection, view, eye, environment.light, focusD, clock, dusk,
                (float) weather.rain, (float) weather.wetness);
    }

    /** Instanced fern/bramble/willowherb understory around the player. */
    public void drawUnderstory(float[] viewProjection, float[] eye, double focusD) {
        double[] pp = Route.roadPoint(focusD, 0, 0);
        float[] playerPos = {(float) pp[0], (float) pp[1], (float) pp[2]};
        understory.shadowVP = lightVP;
        understory.shadowEnabled = shadowEnabled;
        understory.draw(viewProjection, eye, playerPos, environment.light, focusD,
                clock, (float) weather.wetness);
    }

    /** Bosco Verde creek ribbons (own program, opaque). */
    public void drawCreek(float[] viewProjection, float[] eye, double focusD) {
        creek.shadowVP = lightVP;
        creek.shadowEnabled = shadowEnabled;
        creek.draw(viewProjection, eye, environment.light, focusD, clock);
    }

    /** Airborne leaves + verge litter (own cutout program). */
    public void drawLeaves(float[] viewProjection, float[] eye, double focusD,
                           double time, double vel, double lat, double wetCar,
                           boolean wrecked, float brake, float lamps) {
        double[] pp = Route.roadPoint(focusD, 0, 0);
        float[] playerPos = {(float) pp[0], (float) pp[1], (float) pp[2]};
        double hd = Route.heading(focusD);
        float[] playerDir = {(float) Math.sin(hd), 0f, (float) -Math.cos(hd)};
        leaves.shadowVP = lightVP;
        leaves.shadowEnabled = shadowEnabled;
        leaves.draw(viewProjection, eye, playerPos, playerDir, environment.light,
                time, focusD, lat, vel, wetCar, weather.rain, wrecked,
                brake, lamps, dusk(), (float) weather.wetness);
    }

    /** Impact debris chips (own instanced program). */
    public void drawDebris(float[] viewProjection, float[] eye) {
        debris.shadowVP = lightVP;
        debris.shadowEnabled = shadowEnabled;
        debris.draw(viewProjection, eye, environment.light);
    }

    /** Blended waterfall veils + the haul rope (own blend state). */
    public void drawWaterFX(float[] viewProjection, float[] eye, double focusD) {
        float dusk = dusk();
        cascata.shadowVP = lightVP;
        cascata.shadowEnabled = shadowEnabled;
        cascata.drawVeils(viewProjection, eye, environment.light, focusD,
                clock, dusk, (float) weather.rain, (float) weather.wetness);
        cable.shadowVP = lightVP;
        cable.shadowEnabled = shadowEnabled;
        cable.drawRope(viewProjection, eye, environment.light, focusD,
                1f / Math.max(1, viewportHeight), proj11);
    }

    /**
     * Dusk factor for the cable-car lamps and warm interiors: the
     * original has a dedicated dusk uniform; the port approximates it
     * from the sun's elevation (1 at horizon, 0 above ~10 degrees).
     */
    private float dusk() {
        return environment.light.dusk;
    }

    /** Draws the viaducts with the masonry atlas material. */
    public void drawBridges(float[] viewProjection, float[] view, float[] projection, float[] eye,
                            double focusD, float brake, float lamps, double lat, double yaw) {
        double[] pp = Route.roadPoint(focusD, lat, 0);
        float[] playerPos = {(float) pp[0], (float) pp[1], (float) pp[2]};
        double hd = Route.heading(focusD) + yaw;
        float[] playerDir = {(float) Math.sin(hd), 0f, (float) -Math.cos(hd)};
        bridges.shadowVP = lightVP;
        bridges.shadowEnabled = shadowEnabled;
        bridges.draw(viewProjection, view, projection, eye, environment.light, focusD,
                (float) weather.wetness, lamps, brake, playerPos, playerDir);
    }

    /** Draws tunnel bores with the enamel atlas material. */
    public void drawTunnels(float[] viewProjection, float[] eye, double focusD,
                            float brake, float lamps, double lat, double yaw) {
        double[] pp = Route.roadPoint(focusD, lat, 0);
        float[] playerPos = {(float) pp[0], (float) pp[1], (float) pp[2]};
        double hd = Route.heading(focusD) + yaw;
        float[] playerDir = {(float) Math.sin(hd), 0f, (float) -Math.cos(hd)};
        tunnels.shadowVP = lightVP;
        tunnels.shadowEnabled = shadowEnabled;
        tunnels.draw(viewProjection, eye, environment.light, focusD, clock,
                (float) weather.wetness, lamps, brake, playerPos, playerDir,
                (float) Route.tunnelShade(focusD));
    }

    /** Draws the current town's buildings (streamed by focus distance). */
    public void drawVillages(float[] viewProjection, float[] eye, double focusD) {
        villages.shadowVP = lightVP;
        villages.shadowEnabled = shadowEnabled;
        villages.draw(viewProjection, eye, environment.light, focusD);
    }

    /** Draws lake-basin tiles near the route start. */
    public void drawBasin(ShaderProgram color, float[] viewProjection, float[] eye, double focusD) {
        basin.draw(color, viewProjection, eye, environment.light, focusD);
    }

    /** Draws the distant ridge window around the player (terrain program). */
    public void drawCrinale(ShaderProgram terrainProgram, boolean textured, int ground, int rock,
                            float[] viewProjection, float[] eye, double focusD) {
        crinale.draw(terrainProgram, textured, ground, rock, viewProjection, eye, environment.light, focusD);
    }

    /** Draws rain streaks (already positioned) with the world program. */
    public void drawRain(ShaderProgram color, float[] viewProjection, float[] eye) {
        if (!rain.visible()) return;
        color.use();
        setWorldUniforms(color, viewProjection, eye);
        rain.draw();
    }

    /** Draws the road ribbon with its surface program. */
    public void drawRoad(float[] viewProjection, float[] eye, double focusD, float clock,
                         float damp, float rain, float under, float timedRun,
                         float brake, float lamps, double lat, double yaw) {
        double[] pp = Route.roadPoint(focusD, lat, 0);
        float[] playerPos = {(float) pp[0], (float) pp[1], (float) pp[2]};
        double hd = Route.heading(focusD) + yaw;
        float[] playerDir = {(float) Math.sin(hd), 0f, (float) -Math.cos(hd)};
        road.shadowVP = lightVP;
        road.shadowEnabled = shadowEnabled;
        road.mirrorTex = mirrorTex;
        road.mirrorVP = mirrorVP;
        road.mirrorReady = mirrorReady;
        road.draw(viewProjection, eye, environment.light, focusD, clock, damp, rain,
                under, timedRun, brake, lamps, playerPos, playerDir, (float) focusD);
    }

    /**
     * Draws the terrain skirt. When {@code textured} is true, {@code program}
     * must be the hill program and the five texture units are bound first
     * (fields/schist/slate/chip/bosco-array); otherwise vertex colours.
     */
    public void drawTerrain(ShaderProgram program, float[] viewProjection, float[] eye,
                            int groundTexture, int rockTexture, int slateTexture,
                            int chipTexture, int boscoTexture, double focusD, boolean textured) {
        program.use();
        setWorldUniforms(program, viewProjection, eye);
        if (textured) {
            double[] pp = Route.roadPoint(focusD, 0, 0);
            program.setVec3("uPlayerPos", (float) pp[0], (float) pp[1], (float) pp[2]);
            program.setFloat("uDamp", (float) weather.wetness);
            program.setFloat("uForest", (float) Route.blend(focusD, Route.FORESTS, 76));
            program.setInt("uFields", 0);
            program.setInt("uSchist", 1);
            program.setInt("uShadowMap", 2);
            program.setInt("uSlate", 3);
            program.setInt("uChip", 4);
            program.setInt("uBosco", 5);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, groundTexture);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE1);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, rockTexture);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE3);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, slateTexture);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE4);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, chipTexture);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE5);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D_ARRAY, boscoTexture);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
        }
        terrain.draw();
        if (textured) {
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE5);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D_ARRAY, 0);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE4);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE3);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE1);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
        }
    }

    /** Draws shadow casters with the depth program bound by the renderer. */
    public void drawDepthCasters(ShaderProgram depth, float[] lightVp, double focusD) {
        depth.setMatrix4("uLightVP", lightVp);
        terrain.draw();
        lamps.draw();
        signs.draw();
        stones.draw(focusD);
        rocks.drawDepth(depth, lightVp, focusD);
        bridges.drawDepth(depth, lightVp, focusD);
        tunnels.draw(focusD);
        villages.drawDepth(depth, lightVp, focusD);
        cascata.drawDepth(depth, lightVp, focusD);
        cable.drawDepth(depth, lightVp, focusD);
        forte.drawDepth(depth, lightVp, focusD);
        stella.drawDepth(depth, lightVp, focusD, clock);
    }

    public void dispose() {
        road.dispose();
        terrain.dispose();
        environment.dispose();
        rain.dispose();
        trees.dispose();
        lamps.dispose();
        bridges.dispose();
        tunnels.dispose();
        villages.dispose();
        signs.dispose();
        basin.dispose();
        crinale.dispose();
        stones.dispose();
        rocks.dispose();
        ivy.dispose();
        sprigs.dispose();
        sites.dispose();
        forte.dispose();
        stella.dispose();
        cascata.dispose();
        cable.dispose();
        understory.dispose();
        creek.dispose();
        leaves.dispose();
        trails.dispose();
        debris.dispose();
        cockpit.dispose();
        lampGlass.dispose();
    }
}
