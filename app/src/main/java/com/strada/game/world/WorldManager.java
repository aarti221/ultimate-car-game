package com.strada.game.world;

import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderProgram;

/** Owns the streamed world systems and their update/draw order. */
public final class WorldManager {
    public final RoadSystem road = new RoadSystem();
    public final TerrainSystem terrain = new TerrainSystem();
    public final Environment environment = new Environment();
    public final WeatherSystem weather = new WeatherSystem();

    public void init() {
        road.init();
        terrain.init();
        environment.init();
    }

    public void update(double playerD) {
        terrain.update(playerD);
        environment.update(playerD);
        weather.climate(weather.mode, playerD);
    }

    public void draw(ShaderProgram color, float[] viewProjection, float[] eye) {
        color.use();
        color.setFloat("uUnlit", 0f);
        color.setMatrix4("uMVP", viewProjection);
        color.setVec3("uLightDir", environment.light.sunDir[0], environment.light.sunDir[1], environment.light.sunDir[2]);
        color.setVec3("uSunColor", environment.light.sunColor[0], environment.light.sunColor[1], environment.light.sunColor[2]);
        color.setVec3("uAmbient", environment.light.ambient[0], environment.light.ambient[1], environment.light.ambient[2]);
        color.setVec3("uFogColor", environment.light.fogColor[0], environment.light.fogColor[1], environment.light.fogColor[2]);
        color.setFloat("uFogStart", environment.light.fogStart);
        color.setFloat("uFogEnd", environment.light.fogEnd);
        color.setVec3("uEye", eye[0], eye[1], eye[2]);
        road.draw();
        terrain.draw();
    }

    public void dispose() {
        road.dispose();
        terrain.dispose();
        environment.dispose();
    }
}
