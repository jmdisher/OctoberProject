package com.jeffdisher.october.server;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.jeffdisher.october.actions.EntityActionSimpleMove;
import com.jeffdisher.october.actions.IEntityActionFromClient;
import com.jeffdisher.october.actions.EntityActionCreativeFlight;
import com.jeffdisher.october.actions.EntityActionOperatorSetLocation;
import com.jeffdisher.october.aspects.AspectRegistry;
import com.jeffdisher.october.aspects.Environment;
import com.jeffdisher.october.aspects.MiscConstants;
import com.jeffdisher.october.data.CuboidData;
import com.jeffdisher.october.data.CuboidHeightMap;
import com.jeffdisher.october.logic.CreatureIdAssigner;
import com.jeffdisher.october.logic.HeightMapHelpers;
import com.jeffdisher.october.logic.OrientationHelpers;
import com.jeffdisher.october.mutations.MutationBlockSetBlock;
import com.jeffdisher.october.net.EntityUpdatePerField;
import com.jeffdisher.october.net.PacketCodec;
import com.jeffdisher.october.net.PacketFromClient;
import com.jeffdisher.october.net.PacketFromServer;
import com.jeffdisher.october.net.Packet_BlockStateUpdate;
import com.jeffdisher.october.net.Packet_ClientJoined;
import com.jeffdisher.october.net.Packet_ClientLeft;
import com.jeffdisher.october.net.Packet_CuboidFragment;
import com.jeffdisher.october.net.Packet_CuboidStart;
import com.jeffdisher.october.net.Packet_EndOfTick;
import com.jeffdisher.october.net.Packet_Entity;
import com.jeffdisher.october.net.Packet_EntityUpdateFromServer;
import com.jeffdisher.october.net.Packet_EventBlock;
import com.jeffdisher.october.net.Packet_EventEntity;
import com.jeffdisher.october.net.Packet_MutationEntityFromClient;
import com.jeffdisher.october.net.Packet_PartialEntity;
import com.jeffdisher.october.net.Packet_PartialEntityUpdateFromServer;
import com.jeffdisher.october.net.Packet_ReceiveChatMessage;
import com.jeffdisher.october.net.Packet_RemoveCuboid;
import com.jeffdisher.october.net.Packet_RemoveEntity;
import com.jeffdisher.october.net.Packet_RemovePassive;
import com.jeffdisher.october.net.Packet_SendChatMessage;
import com.jeffdisher.october.net.Packet_SendPartialPassive;
import com.jeffdisher.october.net.Packet_SendPartialPassiveUpdate;
import com.jeffdisher.october.net.Packet_ServerSendConfigUpdate;
import com.jeffdisher.october.persistence.ResourceLoader;
import com.jeffdisher.october.persistence.SuspendedCuboid;
import com.jeffdisher.october.persistence.SuspendedEntity;
import com.jeffdisher.october.subactions.EntitySubActionChangeHotbarSlot;
import com.jeffdisher.october.subactions.EntitySubActionIncrementalBlockBreak;
import com.jeffdisher.october.subactions.EntitySubActionSetBlockLogicState;
import com.jeffdisher.october.subactions.EntitySubActionSetDayAndSpawn;
import com.jeffdisher.october.subactions.EntitySubActionRequestItemPickUp;
import com.jeffdisher.october.types.AbsoluteLocation;
import com.jeffdisher.october.types.Block;
import com.jeffdisher.october.types.BlockAddress;
import com.jeffdisher.october.types.CreatureEntity;
import com.jeffdisher.october.types.CuboidAddress;
import com.jeffdisher.october.types.Difficulty;
import com.jeffdisher.october.types.Entity;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.EntityType;
import com.jeffdisher.october.types.IEntitySubAction;
import com.jeffdisher.october.types.IMutablePlayerEntity;
import com.jeffdisher.october.types.Inventory;
import com.jeffdisher.october.types.Item;
import com.jeffdisher.october.types.MutableEntity;
import com.jeffdisher.october.types.PartialEntity;
import com.jeffdisher.october.types.WorldConfig;
import com.jeffdisher.october.utils.CuboidGenerator;
import com.jeffdisher.october.utils.Encoding;
import com.jeffdisher.october.worldgen.FlatWorldGenerator;
import com.jeffdisher.october.worldgen.IWorldGenerator;
import com.jeffdisher.october.worldgen.PreloadedWorldGenerator;
import com.jeffdisher.october.worldgen.WorldGenConfig;
import com.jeffdisher.october.worldgen.WorldGenHelpers;


public class TestServerRunner
{
	public static final int MAX_THREADS_FOR_SERVER = 8;

	@ClassRule
	public static TemporaryFolder DIRECTORY = new TemporaryFolder();
	private static Environment ENV;
	private static Item STONE_ITEM;
	private static Block STONE;
	private static Block CUBOID_LOADER;
	private static EntityType COW;
	@BeforeClass
	public static void setup() throws Throwable
	{
		ENV = Environment.createSharedInstance();
		STONE_ITEM = ENV.items.getItemById("op.stone");
		STONE = ENV.blocks.fromItem(STONE_ITEM);
		CUBOID_LOADER = ENV.blocks.fromItem(ENV.items.getItemById("op.cuboid_loader"));
		COW = ENV.creatures.getTypeById("op.cow");
	}
	@AfterClass
	public static void tearDown()
	{
		Environment.clearSharedInstance();
	}

	@Test
	public void startStop() throws Throwable
	{
		// Get the starting number of threads in our group.
		int startingActiveCount = Thread.currentThread().getThreadGroup().activeCount();
		TestAdapter network = new TestAdapter();
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, ServerRunner.DEFAULT_MILLIS_PER_TICK
			, network
			, new ResourceLoader(DIRECTORY.newFolder(), new PreloadedWorldGenerator(), new WorldConfig())
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, new WorldConfig()
		);
		// We expect to see an extra 6 threads:  ServerRunner, CuboidLoader, and 4xTickRunner.
		Assert.assertEquals(startingActiveCount + MAX_THREADS_FOR_SERVER, Thread.currentThread().getThreadGroup().activeCount());
		runner.shutdown();
		
		// Verify that the threads have stopped.
		Assert.assertEquals(startingActiveCount, Thread.currentThread().getThreadGroup().activeCount());
	}

	@Test
	public void twoClients() throws Throwable
	{
		// Just connect two clients and verify that they see themselves and each other.
		TestAdapter network = new TestAdapter();
		
		PreloadedWorldGenerator generator = new PreloadedWorldGenerator();
		_loadDefaultMap(generator);
		
		WorldConfig config = new WorldConfig();
		ResourceLoader cuboidLoader = new ResourceLoader(DIRECTORY.newFolder(), generator, config);
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, ServerRunner.DEFAULT_MILLIS_PER_TICK
			, network
			, cuboidLoader
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, new WorldConfig()
		);
		IServerAdapter.IListener server = network.waitForServer(1);
		int clientId1 = 1;
		int clientId2 = 2;
		network.prepareForClient(clientId1);
		network.prepareForClient(clientId2);
		server.clientConnected(clientId1, null, "name1", 1);
		server.clientConnected(clientId2, null, "name1", 1);
		Entity entity1_1 = network.waitForThisEntity(clientId1);
		Assert.assertNotNull(entity1_1);
		PartialEntity entity1_2 = network.waitForPeerEntity(clientId1, clientId2);
		Assert.assertNotNull(entity1_2);
		PartialEntity entity2_1 = network.waitForPeerEntity(clientId2, clientId1);
		Assert.assertNotNull(entity2_1);
		Entity entity2_2 = network.waitForThisEntity(clientId2);
		Assert.assertNotNull(entity2_2);
		Assert.assertEquals(2, monitoringAgent.getClientsCopy().size());
		server.clientDisconnected(1);
		network.resetClient(1);
		server.clientDisconnected(2);
		network.resetClient(2);
		Assert.assertEquals(0, monitoringAgent.getClientsCopy().size());
		runner.shutdown();
	}

	@Test
	public void multiPhase() throws Throwable
	{
		TestAdapter network = new TestAdapter();
		
		// Create a world with a stone cuboid and an air cuboid on top.
		PreloadedWorldGenerator generator = new PreloadedWorldGenerator();
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR));
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, -1), STONE));
		
		WorldConfig config = new WorldConfig();
		ResourceLoader cuboidLoader = new ResourceLoader(DIRECTORY.newFolder(), generator, config);
		
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, ServerRunner.DEFAULT_MILLIS_PER_TICK
			, network
			, cuboidLoader
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, new WorldConfig()
		);
		IServerAdapter.IListener server = network.waitForServer(1);
		int clientId = 1;
		network.prepareForClient(clientId);
		server.clientConnected(clientId, null, "name", 1);
		Entity entity = network.waitForThisEntity(clientId);
		Assert.assertNotNull(entity);
		// (we also want to wait until the server has loaded the cuboids, since this change reads them)
		network.waitForCuboidAddedCount(clientId, 2);
		
		// Break a block in 2 steps, observing the changes coming out.
		AbsoluteLocation changeLocation = new AbsoluteLocation(0, 1, -1);
		EntitySubActionIncrementalBlockBreak break1 = new EntitySubActionIncrementalBlockBreak(changeLocation);
		network.receiveFromClient(clientId, _wrapSubAction(break1), 1L);
		// EntityChangeIncrementalBlockBreak consumes energy and then breaks the block so we should see 2 changes.
		Object mutation = network.waitForUpdate(clientId, 0);
		Assert.assertTrue(mutation instanceof EntityUpdatePerField);
		mutation = network.waitForUpdate(clientId, 1);
		Assert.assertTrue(mutation instanceof MutationBlockSetBlock);
		
		// Send it again and see the block break.
		network.receiveFromClient(clientId, _wrapSubAction(break1), 2L);
		// EntityChangeIncrementalBlockBreak consumes energy and then breaks the block so we should see 2 changes.
		mutation = network.waitForUpdate(clientId, 2);
		Assert.assertTrue(mutation instanceof EntityUpdatePerField);
		mutation = network.waitForUpdate(clientId, 3);
		Assert.assertTrue(mutation instanceof MutationBlockSetBlock);
		
		runner.shutdown();
	}

	@Test
	public void dependentEntityChanges() throws Throwable
	{
		// Send a basic dependent change to verify that the ServerRunner's internal calls are unwrapped correctly.
		TestAdapter network = new TestAdapter();
		
		// Fill the cuboid with chests and put some items into one, so we can pull them out.
		PreloadedWorldGenerator generator = new PreloadedWorldGenerator();
		CuboidAddress addressAir = CuboidAddress.fromInt(0, 0, 0);
		CuboidData cuboidAir = CuboidGenerator.createFilledCuboid(addressAir, ENV.special.AIR);
		generator.preload(cuboidAir);
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, -1), STONE));
		CuboidAddress addressChest = CuboidAddress.fromInt(0, 0, -1);
		Block chest = ENV.blocks.fromItem(ENV.items.getItemById("op.chest"));
		CuboidData cuboidChest = CuboidGenerator.createFilledCuboid(addressChest, chest);
		generator.preload(cuboidChest);
		
		WorldConfig config = new WorldConfig();
		ResourceLoader cuboidLoader = new ResourceLoader(DIRECTORY.newFolder(), generator, config);
		
		Inventory inventory = Inventory.start(ENV.stations.getNormalInventorySize(chest)).addStackable(STONE.item(), 2).finish();
		cuboidChest.setDataSpecial(AspectRegistry.INVENTORY, BlockAddress.fromInt(0, 0, 31), inventory);
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, ServerRunner.DEFAULT_MILLIS_PER_TICK
			, network
			, cuboidLoader
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, new WorldConfig()
		);
		IServerAdapter.IListener server = network.waitForServer(1);
		int clientId = 1;
		network.prepareForClient(clientId);
		server.clientConnected(clientId, null, "name", 1);
		Entity entity = network.waitForThisEntity(clientId);
		Assert.assertNotNull(entity);
		
		// Wait until the cuboids are loaded.
		network.waitForCuboidAddedCount(clientId, 2);
		
		// Pick these from the inventory and observe that they appear 2 ticks later.
		// We will assume the inventory key is 1.
		int blockInventoryKey = 1;
		network.receiveFromClient(clientId, _wrapSubAction(new EntitySubActionRequestItemPickUp(new AbsoluteLocation(0, 0, -1), blockInventoryKey, 1, Inventory.INVENTORY_ASPECT_INVENTORY)), 1L);
		
		// The first tick won't change anything (as requesting inventory doesn't change the entity).
		// The second will change the block (extracting from the inventory).
		// The third will change the entity (receiving the items).
		Object change0 = network.waitForUpdate(clientId, 0);
		Assert.assertTrue(change0 instanceof MutationBlockSetBlock);
		Object change1 = network.waitForUpdate(clientId, 1);
		Assert.assertTrue(change1 instanceof EntityUpdatePerField);
		
		runner.shutdown();
	}

	@Test
	public void entityFalling() throws Throwable
	{
		// Do nothing and observe that the entity doesn't fall, since that is now client-owned state.
		TestAdapter network = new TestAdapter();
		
		PreloadedWorldGenerator generator = new PreloadedWorldGenerator();
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR));
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, -1), ENV.special.AIR));
		
		WorldConfig config = new WorldConfig();
		ResourceLoader cuboidLoader = new ResourceLoader(DIRECTORY.newFolder(), generator, config);
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, ServerRunner.DEFAULT_MILLIS_PER_TICK
			, network
			, cuboidLoader
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, new WorldConfig()
		);
		IServerAdapter.IListener server = network.waitForServer(1);
		int clientId = 1;
		network.prepareForClient(clientId);
		server.clientConnected(clientId, null, "name", 1);
		Entity entity = network.waitForThisEntity(clientId);
		Assert.assertNotNull(entity);
		EntityLocation start = entity.location();
		// We also want to wait for the world to load before we start moving (we run the local mutation against a fake
		// cuboid so we will need the server to have loaded something to get the same answer).
		network.waitForCuboidAddedCount(clientId, 2);
		
		// Watch the entity fall as a result of implicit changes.
		Object change0 = network.waitForUpdate(clientId, 1);
		Assert.assertTrue(change0 instanceof EntityUpdatePerField);
		MutableEntity mutable = MutableEntity.existing(entity);
		((EntityUpdatePerField)change0).applyToEntity(mutable);
		Assert.assertEquals(mutable.newLocation.z(), start.z(), 0.001f);
		Object change1 = network.waitForUpdate(clientId, 2);
		Assert.assertTrue(change1 instanceof EntityUpdatePerField);
		((EntityUpdatePerField)change1).applyToEntity(mutable);
		Assert.assertEquals(mutable.newLocation.z(), start.z(), 0.001f);
		
		runner.shutdown();
	}

	@Test
	public void clientJoinAndDepart() throws Throwable
	{
		// Connect 2 clients and verify that 1 can see the other when they disconnect.
		TestAdapter network = new TestAdapter();
		
		PreloadedWorldGenerator generator = new PreloadedWorldGenerator();
		_loadDefaultMap(generator);
		
		WorldConfig config = new WorldConfig();
		ResourceLoader cuboidLoader = new ResourceLoader(DIRECTORY.newFolder(), generator, config);
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, ServerRunner.DEFAULT_MILLIS_PER_TICK
			, network
			, cuboidLoader
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, new WorldConfig()
		);
		IServerAdapter.IListener server = network.waitForServer(1);
		int clientId1 = 1;
		int clientId2 = 2;
		network.prepareForClient(clientId1);
		network.prepareForClient(clientId2);
		server.clientConnected(clientId1, null, "name1", 1);
		server.clientConnected(clientId2, null, "name2", 1);
		Assert.assertEquals("name2", network.waitForClientJoin(clientId1, clientId2));
		Assert.assertEquals("name1", network.waitForClientJoin(clientId2, clientId1));
		Entity entity1_1 = network.waitForThisEntity(clientId1);
		Assert.assertNotNull(entity1_1);
		PartialEntity entity1_2 = network.waitForPeerEntity(clientId1, clientId2);
		Assert.assertNotNull(entity1_2);
		PartialEntity entity2_1 = network.waitForPeerEntity(clientId2, clientId1);
		Assert.assertNotNull(entity2_1);
		Entity entity2_2 = network.waitForThisEntity(clientId2);
		Assert.assertNotNull(entity2_2);
		server.clientDisconnected(1);
		network.resetClient(1);
		network.waitForClientLeave(clientId2, clientId1);
		
		// For them to disappear.
		network.waitForEntityRemoval(clientId2, clientId1);
		
		server.clientDisconnected(2);
		network.resetClient(2);
		runner.shutdown();
	}

	@Test
	public void changesCuboidsWhileMoving() throws Throwable
	{
		// Connect a client and have them walk over a cuboid boundary so that cuboids are removed.
		TestAdapter network = new TestAdapter();
		
		PreloadedWorldGenerator generator = new PreloadedWorldGenerator();
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(1, 0, -1), STONE));
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(1, 0, 0), ENV.special.AIR));
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, -1), STONE));
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR));
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(-1, 0, -1), STONE));
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(-1, 0, 0), ENV.special.AIR));
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(-2, 0, -1), STONE));
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(-2, 0, 0), ENV.special.AIR));
		
		WorldConfig config = new WorldConfig();
		ResourceLoader cuboidLoader = new ResourceLoader(DIRECTORY.newFolder(), generator, config);
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, ServerRunner.DEFAULT_MILLIS_PER_TICK
			, network
			, cuboidLoader
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, new WorldConfig()
		);
		IServerAdapter.IListener server = network.waitForServer(1);
		int clientId1 = 1;
		network.prepareForClient(clientId1);
		server.clientConnected(clientId1, null, "name", 1);
		Entity entity1 = network.waitForThisEntity(clientId1);
		Assert.assertNotNull(entity1);
		
		// We expect to see 6 cuboids loaded (not the -2).
		network.waitForCuboidAddedCount(clientId1, 6);
		
		// Now, we want to take a step to the West and see 2 new cuboids added and 2 removed.
		EntityActionSimpleMove<IMutablePlayerEntity> move = new EntityActionSimpleMove<>(-0.2f, 0.0f, EntityActionSimpleMove.Intensity.WALKING, OrientationHelpers.YAW_WEST, OrientationHelpers.PITCH_FLAT, null);
		network.receiveFromClient(clientId1, move, 1L);
		
		network.waitForCuboidRemovedCount(clientId1, 2);
		network.waitForCuboidAddedCount(clientId1, 8);
		
		server.clientDisconnected(clientId1);
		network.resetClient(clientId1);
		runner.shutdown();
	}

	@Test
	public void clientRejoin() throws Throwable
	{
		// Connect a client, change something about them, disconnect, then reconnect and verify the change is still present.
		TestAdapter network = new TestAdapter();
		
		PreloadedWorldGenerator generator = new PreloadedWorldGenerator();
		_loadDefaultMap(generator);
		
		WorldConfig config = new WorldConfig();
		ResourceLoader cuboidLoader = new ResourceLoader(DIRECTORY.newFolder(), generator, config);
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, ServerRunner.DEFAULT_MILLIS_PER_TICK
			, network
			, cuboidLoader
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, new WorldConfig()
		);
		IServerAdapter.IListener server = network.waitForServer(1);
		int clientId1 = 1;
		
		// Connect.
		network.prepareForClient(clientId1);
		server.clientConnected(clientId1, null, "name", 1);
		Entity entity1 = network.waitForThisEntity(clientId1);
		Assert.assertNotNull(entity1);
		Assert.assertEquals(0, entity1.hotbarIndex());
		
		// Change something - just change the selected hotbar slot.
		network.receiveFromClient(clientId1, _wrapSubAction(new EntitySubActionChangeHotbarSlot(1)), 1L);
		Object change0 = network.waitForUpdate(clientId1, 0);
		Assert.assertTrue(change0 instanceof EntityUpdatePerField);
		
		// Disconnect.
		server.clientDisconnected(clientId1);
		// (remove this manually since we can't be there to see ourselves be removed).
		network.resetClient(clientId1);
		
		// Reconnect and verify that the change is visible.
		network.prepareForClient(clientId1);
		server.clientConnected(clientId1, null, "name", 1);
		entity1 = network.waitForThisEntity(clientId1);
		Assert.assertNotNull(entity1);
		Assert.assertEquals(1, entity1.hotbarIndex());
		
		server.clientDisconnected(clientId1);
		network.resetClient(clientId1);
		runner.shutdown();
	}

	@Test
	public void clientRejoinCreatures() throws Throwable
	{
		// Connect a client, observe the creatures, then reconnect to see that they have been reloaded with new IDs but that there is the same number.
		TestAdapter network = new TestAdapter();
		// We will use a special cuboid generator which only generates the one cuboid with a well-defined population of creatures.
		_SkyBlockGenerator cuboidGenerator = new _SkyBlockGenerator(null);
		WorldConfig config = new WorldConfig();
		config.worldSpawn = MutableEntity.TESTING_LOCATION.getBlockLocation();
		ResourceLoader cuboidLoader = new ResourceLoader(DIRECTORY.newFolder(), cuboidGenerator, config);
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		// We use peaceful here so that the behaviour is deterministic (no dynamic spawning).
		config.difficulty = Difficulty.PEACEFUL;
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, ServerRunner.DEFAULT_MILLIS_PER_TICK
			, network
			, cuboidLoader
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, config
		);
		IServerAdapter.IListener server = network.waitForServer(1);
		int clientId1 = 1;
		
		// Connect.
		network.prepareForClient(clientId1);
		server.clientConnected(clientId1, null, "name", 1);
		Entity entity1 = network.waitForThisEntity(clientId1);
		Assert.assertNotNull(entity1);
		
		// We will change the world spawn now the entity has been created so that the creatures will despawn on disconnect.
		// (this is a shared config instance, by design)
		config.worldSpawn = new AbsoluteLocation(1000, 1000, 1000);
		
		// We expect to see a cow.
		PartialEntity cow = network.waitForPeerEntity(clientId1, -1);
		Assert.assertEquals(COW, cow.type());
		
		// Disconnect.
		server.clientDisconnected(clientId1);
		// (remove this manually since we can't be there to see ourselves be removed).
		network.resetClient(clientId1);
		
		// Reconnect immediately to verify that the creature still has the same ID (due to cuboid keep-alive).
		network.prepareForClient(clientId1);
		server.clientConnected(clientId1, null, "name", 1);
		entity1 = network.waitForThisEntity(clientId1);
		Assert.assertNotNull(entity1);
		cow = network.waitForPeerEntity(clientId1, -1);
		Assert.assertEquals(COW, cow.type());
		
		// Now, disconnect and wait for the keep-alive timer to expire to show that the same entity now has a new ID.
		server.clientDisconnected(clientId1);
		network.resetClient(clientId1);
		// (wait for the keep-alive timeout to expire)
		int cuboidKeepAliveTicks = (int)(MiscConstants.CUBOID_KEEP_ALIVE_MILLIS / ServerRunner.DEFAULT_MILLIS_PER_TICK);
		network.waitForServer(cuboidKeepAliveTicks);
		
		// Reconnect and verify that the creatures are the same but with different IDs.
		network.prepareForClient(clientId1);
		server.clientConnected(clientId1, null, "name", 1);
		entity1 = network.waitForThisEntity(clientId1);
		Assert.assertNotNull(entity1);
		
		// NOTE:  In the future, this may not be a valid check since this assumes that they are renumbered since they are being reloaded.
		cow = network.waitForPeerEntity(clientId1, -2);
		Assert.assertEquals(COW, cow.type());
		
		// We shouldn't see any other entities (no duplicated creature state).
		Assert.assertEquals(1, network.clientPartialEntities.get(clientId1).size());
		
		// Verify that the monitoring agent sees consistent data.
		Assert.assertEquals(1, monitoringAgent.getClientsCopy().size());
		Assert.assertEquals(1, monitoringAgent.getLastSnapshot().creatures().size());
		
		server.clientDisconnected(clientId1);
		network.resetClient(clientId1);
		runner.shutdown();
	}

	@Test
	public void configBroadcast() throws Throwable
	{
		TestAdapter network = new TestAdapter();
		WorldConfig config = new WorldConfig();
		config.worldSpawn = MutableEntity.TESTING_LOCATION.getBlockLocation();
		WorldGenConfig worldGenConfig = WorldGenHelpers.buildDefaultWorldGenConfig(ENV);
		ResourceLoader cuboidLoader = new ResourceLoader(DIRECTORY.newFolder(), new FlatWorldGenerator(worldGenConfig, false), config);
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, ServerRunner.DEFAULT_MILLIS_PER_TICK
			, network
			, cuboidLoader
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, config
		);
		IServerAdapter.IListener server = network.waitForServer(1);
		
		// We need to attach a single client.
		int clientId1 = 1;
		network.prepareForClient(clientId1);
		server.clientConnected(clientId1, null, "name", 1);
		Entity entity1 = network.waitForThisEntity(clientId1);
		Assert.assertNotNull(entity1);
		
		// Now, we can request a broadcast.
		monitoringAgent.getCommandSink().requestConfigBroadcast();
		WorldConfig foundConfig = network.waitForConfig();
		
		// The config is decoded from the packet so we can only compare the elements which are sent.
		Assert.assertEquals(config.ticksPerDay, foundConfig.ticksPerDay);
		Assert.assertEquals(config.dayStartTick, foundConfig.dayStartTick);
		
		server.clientDisconnected(clientId1);
		network.resetClient(clientId1);
		runner.shutdown();
	}

	@Test
	public void entityVisibilityRange() throws Throwable
	{
		// We want to connect 2 clients and teleport them between different isolated cuboids, showing what comes in/out of visiblity.
		TestAdapter network = new TestAdapter();
		// We will use a special cuboid generator which only generates the one cuboid with a well-defined population of creatures.
		CuboidAddress otherIsland = CuboidAddress.fromInt(10, 10, 10);
		_SkyBlockGenerator cuboidGenerator = new _SkyBlockGenerator(otherIsland);
		WorldConfig config = new WorldConfig();
		config.worldSpawn = MutableEntity.TESTING_LOCATION.getBlockLocation();
		ResourceLoader cuboidLoader = new ResourceLoader(DIRECTORY.newFolder(), cuboidGenerator, config);
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		// We use peaceful here so that the behaviour is deterministic (no dynamic spawning).
		config.difficulty = Difficulty.PEACEFUL;
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, ServerRunner.DEFAULT_MILLIS_PER_TICK
			, network
			, cuboidLoader
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, config
		);
		IServerAdapter.IListener server = network.waitForServer(1);
		
		// Connect 1.
		int clientId1 = 1;
		network.prepareForClient(clientId1);
		server.clientConnected(clientId1, null, "client1", 1);
		Entity entity1 = network.waitForThisEntity(clientId1);
		Assert.assertNotNull(entity1);
		
		// Connect 2.
		int clientId2 = 2;
		network.prepareForClient(clientId2);
		server.clientConnected(clientId2, null, "client2", 1);
		Entity entity2 = network.waitForThisEntity(clientId2);
		Assert.assertNotNull(entity2);
		
		// We expect them both to see a cow and the other client.
		Assert.assertEquals(COW, network.waitForPeerEntity(clientId1, -1).type());
		Assert.assertEquals(ENV.creatures.PLAYER, network.waitForPeerEntity(clientId1, clientId2).type());
		Assert.assertEquals(COW, network.waitForPeerEntity(clientId2, -1).type());
		Assert.assertEquals(ENV.creatures.PLAYER, network.waitForPeerEntity(clientId2, clientId1).type());
		
		// Now, teleport one of the entities to the other island.
		EntityLocation islandBase = otherIsland.getBase().toEntityLocation();
		EntityLocation teleportTarget = new EntityLocation(islandBase.x() + 1.0f, islandBase.y() + 1.0f, islandBase.z() + 1.0f);
		EntityActionOperatorSetLocation command = new EntityActionOperatorSetLocation(teleportTarget);
		monitoringAgent.getCommandSink().submitEntityMutation(clientId2, command);
		
		// Wait for the old entities to disappear and the new cow to appear.
		network.waitForEntityRemoval(clientId2, -1);
		network.waitForEntityRemoval(clientId2, clientId1);
		Assert.assertEquals(COW, network.waitForPeerEntity(clientId2, -2).type());
		network.waitForEntityRemoval(clientId1, clientId2);
		
		// Move the other entity to this same location and observe the updates from their perspective.
		monitoringAgent.getCommandSink().submitEntityMutation(clientId1, command);
		network.waitForEntityRemoval(clientId1, -1);
		Assert.assertEquals(COW, network.waitForPeerEntity(clientId1, -2).type());
		Assert.assertEquals(ENV.creatures.PLAYER, network.waitForPeerEntity(clientId1, clientId2).type());
		Assert.assertEquals(ENV.creatures.PLAYER, network.waitForPeerEntity(clientId2, clientId1).type());
		
		server.clientDisconnected(clientId1);
		server.clientDisconnected(clientId2);
		network.resetClient(clientId1);
		network.resetClient(clientId2);
		runner.shutdown();
	}

	@Test
	public void configBroadcastOnDayReset() throws Throwable
	{
		TestAdapter network = new TestAdapter();
		IWorldGenerator worldGen = new IWorldGenerator() {
			@Override
			public SuspendedCuboid<CuboidData> generateCuboid(CreatureIdAssigner creatureIdAssigner, CuboidAddress address, long gameTimeMillis)
			{
				// If this is above 0, make it air, if below, make it stone.
				Block fill = (address.z() >= 0)
						? ENV.special.AIR
						: STONE
					;
				CuboidData cuboid = CuboidGenerator.createFilledCuboid(address, fill);
				// If it is 0, 0, 0, add a bed at 1,1,1.
				if (address.equals(CuboidAddress.fromInt(0, 0, 0)))
				{
					cuboid.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(1, 1, 1), ENV.items.getItemById("op.bed").number());
				}
				return new SuspendedCuboid<>(cuboid
						, HeightMapHelpers.buildHeightMap(cuboid)
						, List.of()
						, List.of()
						, Map.of()
						, List.of()
				);
			}
			@Override
			public EntityLocation getDefaultSpawnLocation()
			{
				return MutableEntity.TESTING_LOCATION;
			}
		};
		WorldConfig config = new WorldConfig();
		config.worldSpawn = MutableEntity.TESTING_LOCATION.getBlockLocation();
		ResourceLoader cuboidLoader = new ResourceLoader(DIRECTORY.newFolder(), worldGen, config);
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, ServerRunner.DEFAULT_MILLIS_PER_TICK
			, network
			, cuboidLoader
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, config
		);
		IServerAdapter.IListener server = network.waitForServer(1);
		
		// We need to attach a single client.
		int clientId1 = 1;
		network.prepareForClient(clientId1);
		server.clientConnected(clientId1, null, "name", 1);
		Entity entity1 = network.waitForThisEntity(clientId1);
		Assert.assertNotNull(entity1);
		
		// Move them slightly so that they aren't on the world spawn.
		EntityActionSimpleMove<IMutablePlayerEntity> move = new EntityActionSimpleMove<>(0.0f, 0.2f, EntityActionSimpleMove.Intensity.WALKING, OrientationHelpers.YAW_NORTH, OrientationHelpers.PITCH_FLAT, null);
		network.receiveFromClient(clientId1, move, 1L);
		Object change0 = network.waitForUpdate(clientId1, 0);
		Assert.assertTrue(change0 instanceof EntityUpdatePerField);
		MutableEntity mutable = MutableEntity.existing(entity1);
		((EntityUpdatePerField) change0).applyToEntity(mutable);
		entity1 = mutable.freeze();
		Assert.assertEquals(MutableEntity.TESTING_LOCATION, entity1.spawnLocation());
		Assert.assertNotEquals(MutableEntity.TESTING_LOCATION, entity1.location());
		
		// Now, inject the action to reset the day and spawn for them.
		Assert.assertEquals(0, config.dayStartTick);
		network.receiveFromClient(clientId1, _wrapSubAction(new EntitySubActionSetDayAndSpawn(new AbsoluteLocation(1, 1, 1))), 2L);
		EntityLocation spawn = entity1.location();
		// Wait for 4 ticks for the broadcast to happen (it since it won't come until "after" the tick where this was scheduled and we may already be waiting for the previous tick).
		network.waitForServer(4L);
		Assert.assertNotEquals(0, network.config.dayStartTick);
		Object change1 = network.waitForUpdate(clientId1, 1);
		Assert.assertTrue(change1 instanceof EntityUpdatePerField);
		mutable = MutableEntity.existing(entity1);
		((EntityUpdatePerField) change1).applyToEntity(mutable);
		entity1 = mutable.freeze();
		Assert.assertEquals(spawn, entity1.spawnLocation());
		
		server.clientDisconnected(clientId1);
		network.resetClient(clientId1);
		runner.shutdown();
	}

	@Test
	public void clientMessages() throws Throwable
	{
		// Connect 2 clients and show different message uses.
		TestAdapter network = new TestAdapter();
		
		PreloadedWorldGenerator generator = new PreloadedWorldGenerator();
		_loadDefaultMap(generator);
		
		WorldConfig config = new WorldConfig();
		ResourceLoader cuboidLoader = new ResourceLoader(DIRECTORY.newFolder(), generator, config);
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, ServerRunner.DEFAULT_MILLIS_PER_TICK
			, network
			, cuboidLoader
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, new WorldConfig()
		);
		IServerAdapter.IListener server = network.waitForServer(1);
		int clientId1 = 1;
		int clientId2 = 2;
		network.prepareForClient(clientId1);
		network.prepareForClient(clientId2);
		server.clientConnected(clientId1, null, "name1", 1);
		server.clientConnected(clientId2, null, "name2", 1);
		Assert.assertEquals("name2", network.waitForClientJoin(clientId1, clientId2));
		Assert.assertEquals("name1", network.waitForClientJoin(clientId2, clientId1));
		Entity entity1_1 = network.waitForThisEntity(clientId1);
		Assert.assertNotNull(entity1_1);
		PartialEntity entity1_2 = network.waitForPeerEntity(clientId1, clientId2);
		Assert.assertNotNull(entity1_2);
		PartialEntity entity2_1 = network.waitForPeerEntity(clientId2, clientId1);
		Assert.assertNotNull(entity2_1);
		Entity entity2_2 = network.waitForThisEntity(clientId2);
		Assert.assertNotNull(entity2_2);
		
		// Now, send some basic messages.
		network.receiveMessageFromClient(clientId1, clientId2, "One to Two");
		network.receiveMessageFromClient(clientId1, 0, "One to All");
		network.receiveMessageFromClient(clientId2, clientId1, "Two to One");
		network.receiveMessageFromClient(clientId2, 0, "Two to All");
		monitoringAgent.getCommandSink().sendChatMessage(clientId1, "Root to One");
		monitoringAgent.getCommandSink().sendChatMessage(clientId2, "Root to Two");
		monitoringAgent.getCommandSink().sendChatMessage(0, "Root to All");
		Assert.assertEquals(clientId1 + ": One to All", network.waitForChatMessage(clientId1, 0));
		Assert.assertEquals(clientId2 + ": Two to One", network.waitForChatMessage(clientId1, 1));
		Assert.assertEquals(clientId2 + ": Two to All", network.waitForChatMessage(clientId1, 2));
		Assert.assertEquals("0: Root to One", network.waitForChatMessage(clientId1, 3));
		Assert.assertEquals("0: Root to All", network.waitForChatMessage(clientId1, 4));
		Assert.assertEquals(clientId1 + ": One to Two", network.waitForChatMessage(clientId2, 0));
		Assert.assertEquals(clientId1 + ": One to All", network.waitForChatMessage(clientId2, 1));
		Assert.assertEquals(clientId2 + ": Two to All", network.waitForChatMessage(clientId2, 2));
		Assert.assertEquals("0: Root to Two", network.waitForChatMessage(clientId2, 3));
		Assert.assertEquals("0: Root to All", network.waitForChatMessage(clientId2, 4));
		
		server.clientDisconnected(1);
		network.resetClient(1);
		server.clientDisconnected(2);
		network.resetClient(2);
		runner.shutdown();
	}

	@Test
	public void pauseAndResume() throws Throwable
	{
		// Show that tick processing resumes after a pause and resume.
		TestAdapter network = new TestAdapter();
		
		PreloadedWorldGenerator generator = new PreloadedWorldGenerator();
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR));
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, -1), ENV.special.AIR));
		
		WorldConfig config = new WorldConfig();
		ResourceLoader cuboidLoader = new ResourceLoader(DIRECTORY.newFolder(), generator, config);
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		// We will use a faster tick speed but this can't get too small or rounding errors will impact movement.
		long millisPerTick = 20L;
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, millisPerTick
			, network
			, cuboidLoader
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, new WorldConfig()
		);
		IServerAdapter.IListener server = network.waitForServer(1);
		int clientId = 1;
		network.prepareForClient(clientId);
		server.clientConnected(clientId, null, "name", 1);
		Entity entity = network.waitForThisEntity(clientId);
		Assert.assertNotNull(entity);
		network.waitForCuboidAddedCount(clientId, 2);
		
		// Pause for several ticks, observe the ticks stopped arriving, then resume and observe that the falling continues as expected.
		monitoringAgent.getCommandSink().pauseTickProcessing();
		// We will get the last tick number since at most 1 more will be produced before the pause is observed.
		long lastTickNumber = monitoringAgent.getLastSnapshot().tickNumber();
		// Pause for 5 ticks.
		Thread.sleep(5 * millisPerTick);
		long laterTickNumber = monitoringAgent.getLastSnapshot().tickNumber();
		Assert.assertTrue((laterTickNumber - lastTickNumber) <= 1);
		monitoringAgent.getCommandSink().resumeTickProcessing();
		
		// Just verify that another few ticks are produced.
		network.waitForServer(2L);
		
		runner.shutdown();
	}

	@Test
	public void clientRejoinCuboidLoader() throws Throwable
	{
		// Connect a client, turn on a cuboid loader and observe the creatures, then reconnect after a while to see that their IDs have not changed (not unloaded).
		TestAdapter network = new TestAdapter();
		// We will use a special cuboid generator which only generates the one cuboid with a well-defined population of creatures.
		IWorldGenerator cuboidGenerator = new IWorldGenerator() {
			@Override
			public SuspendedCuboid<CuboidData> generateCuboid(CreatureIdAssigner creatureIdAssigner, CuboidAddress address, long gameTimeMillis)
			{
				SuspendedCuboid<CuboidData> data;
				CuboidData raw = CuboidGenerator.createFilledCuboid(address, ENV.special.AIR);
				if (address.equals(CuboidAddress.fromInt(0, 0, 0)))
				{
					CuboidGenerator.fillPlane(raw, (byte)0, STONE);
					BlockAddress blockAddress = BlockAddress.fromInt(0, 1, 1);
					raw.setData15(AspectRegistry.BLOCK, blockAddress, CUBOID_LOADER.item().number());
					CuboidHeightMap heightMap = HeightMapHelpers.buildHeightMap(raw);
					EntityLocation base = address.getBase().toEntityLocation();
					CreatureEntity cow = CreatureEntity.create(creatureIdAssigner.next()
						, COW
						, new EntityLocation(base.x() + 30.0f, base.y() + 0.0f, base.z() + 1.0f)
						, gameTimeMillis
					);
					// Pre-register the periodic callback for the cuboid loader.
					Map<BlockAddress, Long> periodicMutationMillis = Map.of(blockAddress, 0L
					);
					data = new SuspendedCuboid<>(raw, heightMap, List.of(cow), List.of(), periodicMutationMillis, List.of());
				}
				else
				{
					CuboidHeightMap heightMap = HeightMapHelpers.buildHeightMap(raw);
					data = new SuspendedCuboid<>(raw, heightMap, List.of(), List.of(), Map.of(), List.of());
				}
				return data;
			}
			@Override
			public EntityLocation getDefaultSpawnLocation()
			{
				// Only called by main.
				throw new AssertionError();
			}
		};
		WorldConfig config = new WorldConfig();
		config.worldSpawn = new AbsoluteLocation(1, 1, 1);
		ResourceLoader cuboidLoader = new ResourceLoader(DIRECTORY.newFolder(), cuboidGenerator, config);
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		// We use peaceful here so that the behaviour is deterministic (no dynamic spawning).
		config.difficulty = Difficulty.PEACEFUL;
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, ServerRunner.DEFAULT_MILLIS_PER_TICK
			, network
			, cuboidLoader
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, config
		);
		IServerAdapter.IListener server = network.waitForServer(1);
		int clientId1 = 1;
		
		// Connect.
		network.prepareForClient(clientId1);
		server.clientConnected(clientId1, null, "name", 1);
		Entity entity1 = network.waitForThisEntity(clientId1);
		Assert.assertNotNull(entity1);
		
		// We want to move the world spawn since it otherwise nullifies this test (as these cuboids will be loaded even without the loader).
		config.worldSpawn = new AbsoluteLocation(256, 256, 0);
		
		// We expect to see a cow.
		PartialEntity cow = network.waitForPeerEntity(clientId1, -1);
		Assert.assertEquals(COW, cow.type());
		
		// Activate the loader.
		EntitySubActionSetBlockLogicState<IMutablePlayerEntity> setLogic = new EntitySubActionSetBlockLogicState<>(new AbsoluteLocation(0, 1, 1), true);
		network.receiveFromClient(clientId1, _wrapSubAction(setLogic), 1L);
		Object mutation = network.waitForUpdate(clientId1, 0);
		Assert.assertTrue(mutation instanceof MutationBlockSetBlock);
		
		// Disconnect.
		server.clientDisconnected(clientId1);
		// (remove this manually since we can't be there to see ourselves be removed).
		network.resetClient(clientId1);
		
		// Wait until this should have unloaded.
		int cuboidKeepAliveTicks = (int)(MiscConstants.CUBOID_KEEP_ALIVE_MILLIS / ServerRunner.DEFAULT_MILLIS_PER_TICK);
		network.waitForServer(cuboidKeepAliveTicks + 1);
		
		// Reconnect to verify that the creature still has the same ID (due to cuboid keep-alive).
		network.prepareForClient(clientId1);
		server.clientConnected(clientId1, null, "name", 1);
		entity1 = network.waitForThisEntity(clientId1);
		Assert.assertNotNull(entity1);
		cow = network.waitForPeerEntity(clientId1, -1);
		Assert.assertEquals(COW, cow.type());
		
		server.clientDisconnected(clientId1);
		network.resetClient(clientId1);
		runner.shutdown();
	}

	@Test
	public void creativeFlight() throws Throwable
	{
		TestAdapter network = new TestAdapter();
		
		// Create a basic world with a cuboid and creative-mode entity.
		PreloadedWorldGenerator generator = new PreloadedWorldGenerator();
		generator.preload(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), STONE));
		
		int clientId = 1;
		MutableEntity mutable = MutableEntity.createForTest(clientId);
		mutable.newLocation = new EntityLocation(10.0f, 10.0f, 10.0f);
		mutable.setCreativeMode(true);
		
		WorldConfig config = new WorldConfig();
		File directory = DIRECTORY.newFolder();
		ResourceLoader cuboidLoader = new ResourceLoader(directory, generator, config);
		cuboidLoader.getResultsAndRequestBackgroundLoad(null, null, List.of(), List.of(clientId), 1000L);
		cuboidLoader.writeBackToDiskAndRetire(List.of(), List.of(new SuspendedEntity(mutable.freeze(), List.of())), 1000L);
		cuboidLoader.shutdown();
		cuboidLoader = new ResourceLoader(directory, generator, config);
		
		MonitoringAgent monitoringAgent = new MonitoringAgent();
		ServerRunner runner = new ServerRunner(MAX_THREADS_FOR_SERVER
			, ServerRunner.DEFAULT_MILLIS_PER_TICK
			, network
			, cuboidLoader
			, () -> System.currentTimeMillis()
			, monitoringAgent
			, new WorldConfig()
		);
		IServerAdapter.IListener server = network.waitForServer(1);
		network.prepareForClient(clientId);
		server.clientConnected(clientId, null, "name", 1);
		Entity entity = network.waitForThisEntity(clientId);
		Assert.assertEquals(mutable.newLocation, entity.location());
		Assert.assertTrue(entity.isCreativeMode());
		network.waitForCuboidAddedCount(clientId, 1);
		
		// Take some small movement with creative flight.
		EntityActionCreativeFlight fly = new EntityActionCreativeFlight(8.0f, 0.0f, 0.0f, (byte)5, (byte)6, null);
		network.receiveFromClient(clientId, fly, 1L);
		Object mutation = network.waitForUpdate(clientId, 0);
		Assert.assertTrue(mutation instanceof EntityUpdatePerField);
		
		// See the change as applied to the mutable.
		((EntityUpdatePerField)mutation).applyToEntity(mutable);
		Assert.assertEquals(new EntityLocation(10.4f, 10.0f, 10.0f), mutable.newLocation);
		Assert.assertEquals(new EntityLocation(8.0f, 0.0f, 0.0f), mutable.newVelocity);
		
		runner.shutdown();
	}


	private static void _loadDefaultMap(PreloadedWorldGenerator generator)
	{
		// Create and load the cuboid full of stone with no inventories.
		CuboidAddress address = CuboidAddress.fromInt(0, 0, 0);
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(address, STONE);
		generator.preload(cuboid);
	}

	private static EntityActionSimpleMove<IMutablePlayerEntity> _wrapSubAction(IEntitySubAction<IMutablePlayerEntity> subAction)
	{
		return new EntityActionSimpleMove<>(0.0f
			, 0.0f
			, EntityActionSimpleMove.Intensity.STANDING
			, OrientationHelpers.YAW_NORTH
			, OrientationHelpers.PITCH_FLAT
			, subAction
		);
	}


	private static class TestAdapter implements IServerAdapter
	{
		public IServerAdapter.IListener server;
		public final Map<Integer, Queue<PacketFromClient>> packets = new HashMap<>();
		// Currently, each client only sees a single full entity - itself.
		public final Map<Integer, Entity> clientFullEntities = new HashMap<>();
		public final Map<Integer, Map<Integer, PartialEntity>> clientPartialEntities = new HashMap<>();
		public final Map<Integer, List<Object>> clientUpdates = new HashMap<>();
		public final Map<Integer, List<String>> chatMessages = new HashMap<>();
		public final Map<Integer, Integer> clientCuboidAddedCount = new HashMap<>();
		public final Map<Integer, Integer> clientCuboidRemovedCount = new HashMap<>();
		public final Map<Integer, Map<Integer, String>> clientConnectedNames = new HashMap<>();
		public long lastTick = 0L;
		public WorldConfig config = null;
		
		// Internal interlock related to disconnect acks.
		private int _pendingDisconnect = 0;
		
		@Override
		public synchronized void readyAndStartListening(IServerAdapter.IListener listener)
		{
			Assert.assertNull(this.server);
			this.server = listener;
			this.notifyAll();
		}
		@Override
		public synchronized PacketFromClient peekOrRemoveNextPacketFromClient(int clientId, PacketFromClient toRemove)
		{
			Queue<PacketFromClient> queue = this.packets.get(clientId);
			if (null != toRemove)
			{
				Assert.assertEquals(toRemove, queue.poll());
			}
			return queue.peek();
		}
		@Override
		public synchronized void sendPacket(int clientId, PacketFromServer packet)
		{
			_lockedSendPacket(clientId, packet);
		}
		@Override
		public OutpacketBuffer openOutputBuffer(int clientId)
		{
			return new OutpacketBuffer(ByteBuffer.allocate(256), 0);
		}
		@Override
		public synchronized void closeOutputBuffer(int clientId, OutpacketBuffer buffer)
		{
			ByteBuffer serialized = buffer.flipAndRemoveBuffer();
			if (null != serialized)
			{
				PacketFromServer packet = (PacketFromServer)PacketCodec.parseAndSeekFlippedBuffer(serialized);
				while (null != packet)
				{
					_lockedSendPacket(clientId, packet);
					packet = (PacketFromServer)PacketCodec.parseAndSeekFlippedBuffer(serialized);
				}
			}
			for (PacketFromServer packet : buffer.removeOverflow())
			{
				_lockedSendPacket(clientId, packet);
			}
		}
		@Override
		public synchronized void testingEndOfTick(long tickNumber)
		{
			// We want to track the progress of the server, no matter who is connected.
			this.lastTick = tickNumber;
			this.notifyAll();
		}
		@Override
		public synchronized void disconnectClient(int clientId)
		{
		}
		@Override
		public synchronized void acknowledgeDisconnect(int clientId)
		{
			while (0 != _pendingDisconnect)
			{
				try
				{
					this.wait();
				}
				catch (InterruptedException e)
				{
					throw new AssertionError(e);
				}
			}
			_pendingDisconnect = clientId;
			this.notifyAll();
		}
		
		public synchronized IServerAdapter.IListener waitForServer(long ticksToAwait) throws InterruptedException
		{
			long targetTick = this.lastTick + ticksToAwait;
			while ((null == this.server) || (this.lastTick < targetTick))
			{
				this.wait();
			}
			return this.server;
		}
		public synchronized void prepareForClient(int clientId)
		{
			Assert.assertFalse(this.packets.containsKey(clientId));
			Assert.assertFalse(this.clientFullEntities.containsKey(clientId));
			Assert.assertFalse(this.clientPartialEntities.containsKey(clientId));
			Assert.assertFalse(this.clientUpdates.containsKey(clientId));
			Assert.assertFalse(this.chatMessages.containsKey(clientId));
			Assert.assertFalse(this.clientCuboidAddedCount.containsKey(clientId));
			Assert.assertFalse(this.clientCuboidRemovedCount.containsKey(clientId));
			Assert.assertFalse(this.clientConnectedNames.containsKey(clientId));
			this.packets.put(clientId, new LinkedList<>());
			this.clientPartialEntities.put(clientId, new HashMap<>());
			this.clientUpdates.put(clientId, new ArrayList<>());
			this.chatMessages.put(clientId, new ArrayList<>());
			this.clientCuboidAddedCount.put(clientId, 0);
			this.clientCuboidRemovedCount.put(clientId, 0);
			this.clientConnectedNames.put(clientId, new HashMap<>());
		}
		public synchronized Entity waitForThisEntity(int clientId) throws InterruptedException
		{
			while (!this.clientFullEntities.containsKey(clientId))
			{
				this.wait();
			}
			return this.clientFullEntities.get(clientId);
		}
		public synchronized PartialEntity waitForPeerEntity(int clientId, int entityId) throws InterruptedException
		{
			Map<Integer, PartialEntity> clientMap = this.clientPartialEntities.get(clientId);
			while (!clientMap.containsKey(entityId))
			{
				this.wait();
			}
			return clientMap.get(entityId);
		}
		public synchronized void waitForEntityRemoval(int clientId, int entityId) throws InterruptedException
		{
			// This only makes sense for partials.
			Map<Integer, PartialEntity> clientMap = this.clientPartialEntities.get(clientId);
			while (clientMap.containsKey(entityId))
			{
				this.wait();
			}
		}
		public synchronized Object waitForUpdate(int clientId, int index) throws InterruptedException
		{
			List<Object> updates = this.clientUpdates.get(clientId);
			while (updates.size() <= index)
			{
				this.wait();
			}
			return updates.get(index);
		}
		public synchronized String waitForChatMessage(int clientId, int index) throws InterruptedException
		{
			List<String> messages = this.chatMessages.get(clientId);
			while (messages.size() <= index)
			{
				this.wait();
			}
			return messages.get(index);
		}
		public synchronized void waitForCuboidAddedCount(int clientId, int count) throws InterruptedException
		{
			while (this.clientCuboidAddedCount.get(clientId) < count)
			{
				this.wait();
			}
		}
		public synchronized void waitForCuboidRemovedCount(int clientId, int count) throws InterruptedException
		{
			while (this.clientCuboidRemovedCount.get(clientId) < count)
			{
				this.wait();
			}
		}
		public void receiveFromClient(int clientId, IEntityActionFromClient<IMutablePlayerEntity> mutation, long commitLevel)
		{
			Packet_MutationEntityFromClient packet = new Packet_MutationEntityFromClient(mutation, commitLevel);
			boolean wasEmpty;
			synchronized (this)
			{
				wasEmpty = this.packets.get(clientId).isEmpty();
				this.packets.get(clientId).add(packet);
			}
			if (wasEmpty)
			{
				this.server.clientReadReady(clientId);
			}
		}
		public void receiveMessageFromClient(int clientId, int targetId, String message)
		{
			Packet_SendChatMessage packet = new Packet_SendChatMessage(targetId, message);
			boolean wasEmpty;
			synchronized (this)
			{
				wasEmpty = this.packets.get(clientId).isEmpty();
				this.packets.get(clientId).add(packet);
			}
			if (wasEmpty)
			{
				this.server.clientReadReady(clientId);
			}
		}
		public synchronized void resetClient(int clientId) throws InterruptedException
		{
			while (clientId != _pendingDisconnect)
			{
				this.wait();
			}
			this.packets.remove(clientId);
			this.clientFullEntities.remove(clientId);
			this.clientPartialEntities.remove(clientId);
			this.clientUpdates.remove(clientId);
			this.chatMessages.remove(clientId);
			this.clientCuboidAddedCount.remove(clientId);
			this.clientCuboidRemovedCount.remove(clientId);
			this.clientConnectedNames.remove(clientId);
			_pendingDisconnect = 0;
			this.notifyAll();
		}
		public synchronized WorldConfig waitForConfig() throws InterruptedException
		{
			while (null == this.config)
			{
				this.wait();
			}
			return this.config;
		}
		public synchronized String waitForClientJoin(int clientId, int otherClient) throws InterruptedException
		{
			while (!this.clientConnectedNames.get(clientId).containsKey(otherClient))
			{
				this.wait();
			}
			return this.clientConnectedNames.get(clientId).get(otherClient);
		}
		public synchronized void waitForClientLeave(int clientId, int otherClient) throws InterruptedException
		{
			while (this.clientConnectedNames.get(clientId).containsKey(otherClient))
			{
				this.wait();
			}
		}
		private void _lockedSendPacket(int clientId, PacketFromServer packet)
		{
			if (packet instanceof Packet_Entity)
			{
				Packet_Entity safe = (Packet_Entity) packet;
				Assert.assertFalse(this.clientFullEntities.containsKey(clientId));
				this.clientFullEntities.put(clientId, safe.entity);
				this.notifyAll();
			}
			else if (packet instanceof Packet_PartialEntity)
			{
				Packet_PartialEntity safe = (Packet_PartialEntity) packet;
				int entityId = safe.entity.id();
				Map<Integer, PartialEntity> clientMap = this.clientPartialEntities.get(clientId);
				Assert.assertFalse(clientMap.containsKey(entityId));
				clientMap.put(entityId, safe.entity);
				this.notifyAll();
			}
			else if (packet instanceof Packet_RemoveEntity)
			{
				Packet_RemoveEntity safe = (Packet_RemoveEntity) packet;
				// This should only ever apply to partials.
				Map<Integer, PartialEntity> clientMap = this.clientPartialEntities.get(clientId);
				Assert.assertTrue(clientMap.containsKey(safe.entityId));
				clientMap.remove(safe.entityId);
				this.notifyAll();
			}
			else if (packet instanceof Packet_SendPartialPassive)
			{
				throw new AssertionError("sendPartialPassive");
			}
			else if (packet instanceof Packet_SendPartialPassiveUpdate)
			{
				throw new AssertionError("sendPartialPassiveUpdate");
			}
			else if (packet instanceof Packet_RemovePassive)
			{
				throw new AssertionError("removePassive");
			}
			else if (packet instanceof Packet_CuboidStart)
			{
				int count = this.clientCuboidAddedCount.get(clientId);
				this.clientCuboidAddedCount.put(clientId, count + 1);
				this.notifyAll();
			}
			else if (packet instanceof Packet_CuboidFragment)
			{
				// We ignore these since we only count the start.
			}
			else if (packet instanceof Packet_RemoveCuboid)
			{
				int count = this.clientCuboidRemovedCount.get(clientId);
				this.clientCuboidRemovedCount.put(clientId, count + 1);
				this.notifyAll();
			}
			else if (packet instanceof Packet_EntityUpdateFromServer)
			{
				Packet_EntityUpdateFromServer safe = (Packet_EntityUpdateFromServer) packet;
				List<Object> updates = this.clientUpdates.get(clientId);
				updates.add(safe.update);
				this.notifyAll();
			}
			else if (packet instanceof Packet_PartialEntityUpdateFromServer)
			{
				Packet_PartialEntityUpdateFromServer safe = (Packet_PartialEntityUpdateFromServer) packet;
				List<Object> updates = this.clientUpdates.get(clientId);
				updates.add(safe.update);
				this.notifyAll();
			}
			else if (packet instanceof Packet_BlockStateUpdate)
			{
				Packet_BlockStateUpdate safe = (Packet_BlockStateUpdate) packet;
				List<Object> updates = this.clientUpdates.get(clientId);
				updates.add(safe.stateUpdate);
				this.notifyAll();
			}
			else if (packet instanceof Packet_EndOfTick)
			{
				// Ignore these, in the common case.
			}
			else if (packet instanceof Packet_ServerSendConfigUpdate)
			{
				Packet_ServerSendConfigUpdate safe = (Packet_ServerSendConfigUpdate) packet;
				// For now, we will assume that there is only one client for tests using this callback
				WorldConfig config = new WorldConfig();
				config.ticksPerDay = safe.ticksPerDay;
				config.dayStartTick = safe.dayStartTick;
				Assert.assertNull(this.config);
				this.config = config;
				this.notifyAll();
			}
			else if (packet instanceof Packet_ClientJoined)
			{
				Packet_ClientJoined safe = (Packet_ClientJoined) packet;
				Map<Integer, String> thisClient = this.clientConnectedNames.get(clientId);
				Assert.assertFalse(thisClient.containsKey(safe.clientId));
				thisClient.put(safe.clientId, safe.clientName);
				this.notifyAll();
			}
			else if (packet instanceof Packet_ClientLeft)
			{
				Packet_ClientLeft safe = (Packet_ClientLeft) packet;
				Map<Integer, String> thisClient = this.clientConnectedNames.get(clientId);
				Assert.assertTrue(thisClient.containsKey(safe.clientId));
				thisClient.remove(safe.clientId);
				this.notifyAll();
			}
			else if (packet instanceof Packet_ReceiveChatMessage)
			{
				Packet_ReceiveChatMessage safe = (Packet_ReceiveChatMessage) packet;
				List<String> messages = this.chatMessages.get(clientId);
				messages.add(safe.sourceId + ": " + safe.message);
				this.notifyAll();
			}
			else if (packet instanceof Packet_EventBlock)
			{
				throw new AssertionError("Unimplemented");
			}
			else if (packet instanceof Packet_EventEntity)
			{
				throw new AssertionError("Unimplemented");
			}
			else
			{
				throw new AssertionError("Unknown packet type");
			}
		}
	}

	private static class _SkyBlockGenerator implements IWorldGenerator
	{
		private final Set<CuboidAddress> _islands;
		public _SkyBlockGenerator(CuboidAddress extraIsland)
		{
			CuboidAddress origin = CuboidAddress.fromInt(0, 0, 0);
			_islands = (null != extraIsland)
					? Set.of(origin, extraIsland)
					: Set.of(origin)
			;
		}
		@Override
		public SuspendedCuboid<CuboidData> generateCuboid(CreatureIdAssigner creatureIdAssigner, CuboidAddress address, long gameTimeMillis)
		{
			// We will only give meaningful shape to the cuboid at 0,0,0.
			SuspendedCuboid<CuboidData> data;
			if (_islands.contains(address))
			{
				// An air cuboid with a layer of stone at the bottom.
				CuboidData raw = CuboidGenerator.createFilledCuboid(address, ENV.special.AIR);
				for (int y = 0; y < Encoding.CUBOID_EDGE_SIZE; ++y)
				{
					for (int x = 0; x < Encoding.CUBOID_EDGE_SIZE; ++x)
					{
						raw.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(x, y, 0), STONE.item().number());
					}
				}
				CuboidHeightMap heightMap = HeightMapHelpers.buildHeightMap(raw);
				EntityLocation base = address.getBase().toEntityLocation();
				CreatureEntity cow = CreatureEntity.create(creatureIdAssigner.next()
						, COW
						, new EntityLocation(base.x() + 30.0f, base.y() + 0.0f, base.z() + 1.0f)
						, gameTimeMillis
				);
				data = new SuspendedCuboid<>(raw, heightMap, List.of(cow), List.of(), Map.of(), List.of());
			}
			else
			{
				CuboidData raw = CuboidGenerator.createFilledCuboid(address, ENV.special.AIR);
				CuboidHeightMap heightMap = HeightMapHelpers.buildHeightMap(raw);
				data = new SuspendedCuboid<>(raw, heightMap, List.of(), List.of(), Map.of(), List.of());
			}
			return data;
		}
		@Override
		public EntityLocation getDefaultSpawnLocation()
		{
			return new EntityLocation(0.0f, 0.0f, 1.0f);
		}
	}
}
