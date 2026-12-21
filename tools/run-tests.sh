#!/usr/bin/env bash
# Compiles the pure-Java simulation core and runs the golden-vector checks
# against data generated from the original JavaScript.
set -euo pipefail
cd "$(dirname "$0")/.."

OUT=build/test-classes
rm -rf "$OUT"
mkdir -p "$OUT"

javac -d "$OUT" \
  app/src/main/java/com/strada/game/world/Route.java \
  app/src/main/java/com/strada/game/world/LandscapePackets.java \
  app/src/main/java/com/strada/game/world/WeatherSystem.java \
  app/src/main/java/com/strada/game/vehicle/VehicleData.java \
  app/src/main/java/com/strada/game/vehicle/VehicleState.java \
  app/src/main/java/com/strada/game/vehicle/VehicleManager.java \
  app/src/main/java/com/strada/game/vehicle/VehicleController.java \
  app/src/main/java/com/strada/game/vehicle/VehicleDamage.java \
  app/src/main/java/com/strada/game/vehicle/TrafficSystem.java \
  app/src/main/java/com/strada/game/vehicle/CruiseControl.java \
  app/src/main/java/com/strada/game/vehicle/RaceManager.java \
  app/src/main/java/com/strada/game/vehicle/PairManager.java \
  app/src/main/java/com/strada/game/physics/BrakeThermals.java \
  app/src/main/java/com/strada/game/physics/Casing.java \
  app/src/main/java/com/strada/game/physics/RoadDetail.java \
  app/src/main/java/com/strada/game/physics/Bays.java \
  app/src/main/java/com/strada/game/physics/SuspensionSystem.java \
  app/src/main/java/com/strada/game/physics/VehiclePhysics.java \
  app/src/main/java/com/strada/game/physics/PhysicsWorld.java \
  app/src/main/java/com/strada/game/physics/CollisionSystem.java \
  app/src/main/java/com/strada/game/engine/GameLoop.java \
  app/src/main/java/com/strada/game/input/InputManager.java \
  app/src/main/java/com/strada/game/input/Feedback.java \
  app/src/main/java/com/strada/game/save/Journey.java \
  app/src/main/java/com/strada/game/graphics/Mat4.java \
  app/src/test/java/com/strada/game/graphics/Mat4Test.java \
  app/src/main/java/com/strada/game/graphics/TextureCap.java \
  app/src/main/java/com/strada/game/graphics/Frustum.java \
  app/src/main/java/com/strada/game/duo/InviteCode.java \
  app/src/main/java/com/strada/game/duo/SignalCipher.java \
  app/src/main/java/com/strada/game/duo/PrivateLink.java \
  app/src/main/java/com/strada/game/duo/Json.java \
  app/src/main/java/com/strada/game/duo/RelayTransport.java \
  tools/relay/DriveRelay.java \
  app/src/main/java/com/strada/game/graphics/CarMeshData.java \
  app/src/main/java/com/strada/game/graphics/Pnt5Data.java \
  app/src/main/java/com/strada/game/graphics/Ser1Data.java \
  app/src/main/java/com/strada/game/world/Gal1Data.java \
  app/src/main/java/com/strada/game/world/LagoData.java \
  app/src/main/java/com/strada/game/graphics/BedData.java \
  app/src/test/java/com/strada/game/world/RouteGoldenTest.java \
  app/src/test/java/com/strada/game/physics/ChassisGoldenTest.java \
  app/src/test/java/com/strada/game/graphics/CarModelTest.java \
  app/src/test/java/com/strada/game/graphics/BridgeTunnelDataTest.java \
  app/src/test/java/com/strada/game/graphics/Ser1DataTest.java \
  app/src/test/java/com/strada/game/graphics/LagoDataTest.java \
  app/src/test/java/com/strada/game/graphics/TextureCapTest.java \
  app/src/test/java/com/strada/game/graphics/FrustumTest.java \
  app/src/test/java/com/strada/game/graphics/CameraMathTest.java \
  app/src/test/java/com/strada/game/duo/InviteCodeTest.java \
  app/src/test/java/com/strada/game/duo/PrivateLinkTest.java \
  app/src/test/java/com/strada/game/duo/DriveLinkTest.java \
  app/src/test/java/com/strada/game/vehicle/PairManagerTest.java \
  app/src/test/java/com/strada/game/graphics/BedDataTest.java \
  app/src/main/java/com/strada/game/world/SiteData.java \
  app/src/test/java/com/strada/game/world/SiteDataTest.java \
  app/src/main/java/com/strada/game/world/MotionData.java \
  app/src/test/java/com/strada/game/world/MotionDataTest.java \
  app/src/main/java/com/strada/game/world/SottoboscoData.java \
  app/src/test/java/com/strada/game/world/SottoboscoDataTest.java \
  app/src/main/java/com/strada/game/world/CreekData.java \
  app/src/test/java/com/strada/game/world/CreekDataTest.java \
  app/src/main/java/com/strada/game/world/PassData.java \
  app/src/test/java/com/strada/game/world/PassDataTest.java \
  app/src/main/java/com/strada/game/world/LeafBladeData.java \
  app/src/test/java/com/strada/game/world/LeafBladeDataTest.java \
  app/src/main/java/com/strada/game/engine/Incident.java \
  app/src/test/java/com/strada/game/engine/IncidentTest.java \
  app/src/test/java/com/strada/game/physics/CollisionTest.java \
  app/src/test/java/com/strada/game/vehicle/CruiseTest.java \
  app/src/test/java/com/strada/game/vehicle/RaceManagerTest.java \
  app/src/test/java/com/strada/game/input/FeedbackTest.java \
  app/src/test/java/com/strada/game/save/JourneyTest.java \
  app/src/main/java/com/strada/game/world/VergeGround.java \
  app/src/main/java/com/strada/game/world/SignSites.java \
  app/src/main/java/com/strada/game/world/SignKitsData.java \
  app/src/test/java/com/strada/game/world/SignDataTest.java \
  app/src/test/java/com/strada/game/world/LandscapePacketsTest.java \
  app/src/main/java/com/strada/game/world/CockpitData.java \
  app/src/test/java/com/strada/game/world/CockpitDataTest.java \
  app/src/main/java/com/strada/game/world/HideGrainData.java \
  app/src/main/java/com/strada/game/world/GripPose.java \
  app/src/main/java/com/strada/game/world/CockpitReadings.java \
  app/src/test/java/com/strada/game/world/CockpitSystemsTest.java \
  app/src/main/java/com/strada/game/world/IvyData.java \
  app/src/test/java/com/strada/game/world/IvyDataTest.java \
  app/src/main/java/com/strada/game/world/SprigsData.java \
  app/src/test/java/com/strada/game/world/SprigsDataTest.java \
  app/src/main/java/com/strada/game/world/LampGlassData.java \
  app/src/test/java/com/strada/game/world/LampGlassDataTest.java

echo "== Landscape packets =="
java -cp "$OUT" com.strada.game.world.LandscapePacketsTest

echo "== Mat4 =="
java -cp "$OUT" com.strada.game.graphics.Mat4Test

echo "== Frustum =="
java -cp "$OUT" com.strada.game.graphics.FrustumTest

echo "== Camera math =="
java -cp "$OUT" com.strada.game.graphics.CameraMathTest

echo "== Invite code =="
java -cp "$OUT" com.strada.game.duo.InviteCodeTest

echo "== Private link =="
java -cp "$OUT" com.strada.game.duo.PrivateLinkTest

echo "== Drive link =="
java -cp "$OUT" com.strada.game.duo.DriveLinkTest

echo "== Pair manager =="
java -cp "$OUT" com.strada.game.vehicle.PairManagerTest

echo "== Route =="
java -cp "$OUT" com.strada.game.world.RouteGoldenTest

echo "== Chassis =="
java -cp "$OUT" com.strada.game.physics.ChassisGoldenTest

echo "== Vehicle models =="
java -cp "$OUT" com.strada.game.graphics.CarModelTest

echo "== Bridge/tunnel data =="
java -cp "$OUT" com.strada.game.graphics.BridgeTunnelDataTest

echo "== Village data =="
java -cp "$OUT" com.strada.game.graphics.Ser1DataTest

echo "== LAGO data =="
java -cp "$OUT" com.strada.game.graphics.LagoDataTest

echo "== Bed data =="
java -cp "$OUT" com.strada.game.graphics.BedDataTest

echo "== Site data =="
java -cp "$OUT" com.strada.game.world.SiteDataTest

echo "== Motion data =="
java -cp "$OUT" com.strada.game.world.MotionDataTest

echo "== Sottobosco data =="
java -cp "$OUT" com.strada.game.world.SottoboscoDataTest

echo "== Creek data =="
java -cp "$OUT" com.strada.game.world.CreekDataTest

echo "== Pass data =="
java -cp "$OUT" com.strada.game.world.PassDataTest

echo "== Leaf blade data =="
java -cp "$OUT" com.strada.game.world.LeafBladeDataTest

echo "== Incident =="
java -cp "$OUT" com.strada.game.engine.IncidentTest

echo "== Collision =="
java -cp "$OUT" com.strada.game.physics.CollisionTest

echo "== Cruise =="
java -cp "$OUT" com.strada.game.vehicle.CruiseTest

echo "== Feedback =="
java -cp "$OUT" com.strada.game.input.FeedbackTest

echo "== Journey =="
java -cp "$OUT" com.strada.game.save.JourneyTest

echo "== Texture cap =="
java -cp "$OUT" com.strada.game.graphics.TextureCapTest

echo "== Race manager =="
java -cp "$OUT" com.strada.game.vehicle.RaceManagerTest

echo "== Sign data =="
java -cp "$OUT" com.strada.game.world.SignDataTest

echo "== Cockpit data =="
java -cp "$OUT" com.strada.game.world.CockpitDataTest

echo "== Cockpit systems =="
java -cp "$OUT" com.strada.game.world.CockpitSystemsTest

echo "== Ivy data =="
java -cp "$OUT" com.strada.game.world.IvyDataTest

echo "== Sprigs data =="
java -cp "$OUT" com.strada.game.world.SprigsDataTest

echo "== Lamp glass data =="
java -cp "$OUT" com.strada.game.world.LampGlassDataTest
