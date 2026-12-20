package com.jeffdisher.october.creatures;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import com.jeffdisher.october.actions.EntityActionSimpleMove;
import com.jeffdisher.october.actions.EntityActionImpregnateCreature;
import com.jeffdisher.october.actions.EntityActionNudge;
import com.jeffdisher.october.actions.EntityActionTakeDamageFromEntity;
import com.jeffdisher.october.aspects.AspectRegistry;
import com.jeffdisher.october.aspects.Environment;
import com.jeffdisher.october.aspects.MiscConstants;
import com.jeffdisher.october.data.CuboidData;
import com.jeffdisher.october.logic.CreatureIdAssigner;
import com.jeffdisher.october.logic.EntityCollection;
import com.jeffdisher.october.pathing.PathLocation;
import com.jeffdisher.october.types.AbsoluteLocation;
import com.jeffdisher.october.types.Block;
import com.jeffdisher.october.types.BlockAddress;
import com.jeffdisher.october.types.ContextBuilder;
import com.jeffdisher.october.types.CreatureEntity;
import com.jeffdisher.october.types.CuboidAddress;
import com.jeffdisher.october.types.Entity;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.EntityType;
import com.jeffdisher.october.types.FacingDirection;
import com.jeffdisher.october.types.IEntityAction;
import com.jeffdisher.october.types.IMutablePlayerEntity;
import com.jeffdisher.october.types.IPassiveAction;
import com.jeffdisher.october.types.Inventory;
import com.jeffdisher.october.types.Item;
import com.jeffdisher.october.types.MinimalEntity;
import com.jeffdisher.october.types.MutableCreature;
import com.jeffdisher.october.types.MutableEntity;
import com.jeffdisher.october.types.PassiveEntity;
import com.jeffdisher.october.types.PassiveType;
import com.jeffdisher.october.types.TickProcessingContext;
import com.jeffdisher.october.types.CreatureEntity.Ephemeral;
import com.jeffdisher.october.utils.CuboidGenerator;
import com.jeffdisher.october.utils.LazyEntityIndex;


public class TestCreatureLogic
{
	private static Environment ENV;
	private static Item WHEAT;
	private static EntityType COW;
	private static EntityType ORC;
	private static EntityType COW_BABY;
	private static EntityType VILLAGER;
	private static EntityType VILLAGER_BABY;
	private static EntityType SPIDER;
	@BeforeClass
	public static void setup() throws Throwable
	{
		ENV = Environment.createSharedInstance();
		WHEAT = ENV.items.getItemById("op.wheat_item");
		COW = ENV.creatures.getTypeById("op.cow");
		ORC = ENV.creatures.getTypeById("op.orc");
		COW_BABY = ENV.creatures.getTypeById("op.cow_baby");
		VILLAGER = ENV.creatures.getTypeById("op.villager");
		VILLAGER_BABY = ENV.creatures.getTypeById("op.villager_baby");
		SPIDER = ENV.creatures.getTypeById("op.spider");
	}
	@AfterClass
	public static void tearDown()
	{
		Environment.clearSharedInstance();
	}

	@Test
	public void leaveWaterWhenDrowning()
	{
		// Verify that idle movement will avoid stopping in the water (these should all jump).
		EntityLocation entityLocation = new EntityLocation(16.0f, 16.0f, 1.0f);
		CreatureEntity entity = CreatureEntity.create(-1, ORC, entityLocation, 0L);
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		_setLayer(input, (byte)1, "op.water_source");
		
		// Even though this is only the idle timeout, we will see a plan made and that it ends above water.
		TickProcessingContext context = ContextBuilder.build()
			.tick((CreatureMovementHelpers.MINIMUM_MILLIS_TO_ACTION / 100L) + 1L)
			.millisPerTick(100L)
			.lookups(ContextBuilder.buildSingleFetcher(input), null, null)
			.fixedRandom(0)
			.finish()
		;
		MutableCreature mutable = MutableCreature.existing(entity);
		mutable.newBreath -= 1;
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(), Map.of(entity.id(), entity));
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutable);
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutable);
		Assert.assertFalse(didTakeAction);
		IEntityAction<MutableCreature> action = CreatureLogic.planNextAction(context
			, mutable
		);
		PlanNoTarget plan = (PlanNoTarget) mutable.movementPlan;
		Assert.assertEquals("SimpleMove(STANDING), by 0.00, 0.00, Sub: Jump", action.toString());
		Assert.assertEquals(2, plan.test_getFullPlan().size());
		Assert.assertEquals(PathLocation.test_raw(new AbsoluteLocation(16, 16, 1), 0, 0, 1), plan.test_getFullPlan().get(0));
		Assert.assertEquals(PathLocation.test_raw(new AbsoluteLocation(16, 16, 2), 0, 0, 0), plan.test_getFullPlan().get(1));
		Assert.assertEquals(EntityActionSimpleMove.Intensity.IDLE_CREATURE, plan.test_getIntensity());
	}

	@Test
	public void orcObserveTargetMove()
	{
		// Show an orc acquiring a target and then updating its path when the target moves.
		EntityLocation orcLocation = new EntityLocation(2.0f, 2.0f, 1.0f);
		CreatureEntity orc = CreatureEntity.create(-1, ORC, orcLocation, 0L);
		EntityLocation playerLocation = new EntityLocation(5.0f, 1.0f, 1.0f);
		Entity player = new Entity(1
			, ENV.creatures.PLAYER
			, false
			, playerLocation
			, EntityLocation.zero()
			, (byte)0
			, (byte)0
			, Inventory.start(10).finish()
			, new int[1]
			, 0
			, null
			, (byte)0
			, (byte)0
			, MiscConstants.MAX_BREATH
			, MutableEntity.TESTING_LOCATION
			, Entity.EMPTY_SHARED
			, Entity.EMPTY_LOCAL
		);
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		
		// We should see them acquire this target.
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		TickProcessingContext context = ContextBuilder.build()
			.tick((CreatureMovementHelpers.MINIMUM_MILLIS_TO_ACTION / 100L) + 1L)
			.millisPerTick(100L)
			.lookups(previousBlockLookUp, new _PairEntityIndex(player, orc), null)
			.fixedRandom(2)
			.finish()
		;
		MutableCreature mutableOrc = MutableCreature.existing(orc);
		
		// First, choose the target.
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(orc.id(), orc));
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableOrc);
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableOrc);
		Assert.assertFalse(didTakeAction);
		IEntityAction<MutableCreature> action = CreatureLogic.planNextAction(context
			, mutableOrc
		);
		Assert.assertNotNull(action);
		DirectWithDistantTarget plan = (DirectWithDistantTarget) mutableOrc.movementPlan;
		Assert.assertEquals(player.id(), mutableOrc.movementPlan.targetEntityId());
		Assert.assertEquals(player.location(), plan.test_getTargetPreviousLocation());
		Assert.assertEquals(player.location(), plan.test_getDirectLocation());
		
		// Now, move the entity and see that the special action updates it.
		EntityLocation newPlayerLocation = new EntityLocation(2.0f, 5.0f, 1.0f);
		player = new Entity(1
			, ENV.creatures.PLAYER
			, false
			, newPlayerLocation
			, EntityLocation.zero()
			, (byte)0
			, (byte)0
			, Inventory.start(10).finish()
			, new int[1]
			, 0
			, null
			, (byte)0
			, (byte)0
			, MiscConstants.MAX_BREATH
			, MutableEntity.TESTING_LOCATION
			, Entity.EMPTY_SHARED
			, Entity.EMPTY_LOCAL
		);
		// Special action is where we account for this targeting update but it doesn't count as a special action.
		context = ContextBuilder.build()
			.tick((CreatureMovementHelpers.MINIMUM_MILLIS_TO_ACTION / 100L) + 1L)
			.lookups(previousBlockLookUp, new _PairEntityIndex(player, orc), null)
			.fixedRandom(2)
			.finish()
		;
		entityCollection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(orc.id(), orc));
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableOrc);
		didTakeAction = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableOrc);
		Assert.assertFalse(didTakeAction);
		// We should now see the updated movement plan.
		plan = (DirectWithDistantTarget) mutableOrc.movementPlan;
		Assert.assertEquals(player.id(), mutableOrc.movementPlan.targetEntityId());
		Assert.assertEquals(player.location(), plan.test_getTargetPreviousLocation());
		Assert.assertEquals(player.location(), plan.test_getDirectLocation());
	}

	@Test
	public void despawnAfterIdleTimeout()
	{
		// We will show that orcs despawn when idle while cows don't.
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		long startTick = 1000L;
		long startMillis = startTick * ContextBuilder.DEFAULT_MILLIS_PER_TICK;
		CreatureEntity orc = _updateKeepAlive(CreatureEntity.create(assigner.next(), ORC, EntityLocation.zero(), 0L), startMillis);
		CreatureEntity cow = _updateKeepAlive(CreatureEntity.create(assigner.next(), COW, EntityLocation.zero(), 0L), startMillis);
		
		// We will take a special action where nothing should happen.
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		// (we won't expose any of the entities since we don't expect targeting).
		_MinimalEntityIndex previousEntityLookUp = new _MinimalEntityIndex(Map.of());
		TickProcessingContext context = ContextBuilder.build()
			.tick(startTick)
			.lookups(previousBlockLookUp, previousEntityLookUp, null)
			.fixedRandom(2)
			.finish()
		;
		MutableCreature mutableCow = MutableCreature.existing(cow);
		MutableCreature mutableOrc = MutableCreature.existing(orc);
		mutableOrc.despawnMillis = startTick * context.millisPerTick + CreatureEntity.MILLIS_UNTIL_NO_ACTION_DESPAWN;
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context
				, EntityCollection.fromMaps(Map.of(), Map.of(cow.id(), cow, orc.id(), orc))
				, mutableCow
		);
		Assert.assertFalse(didTakeAction);
		Assert.assertFalse(mutableCow.shouldTakeActionInTick);
		Assert.assertEquals((byte)40, mutableCow.newHealth);
		didTakeAction = CreatureLogic.didTakeSpecialActions(context
				, EntityCollection.fromMaps(Map.of(), Map.of(cow.id(), cow, orc.id(), orc))
				, mutableOrc
		);
		Assert.assertFalse(didTakeAction);
		Assert.assertFalse(mutableCow.shouldTakeActionInTick);
		Assert.assertEquals((byte)20, mutableOrc.newHealth);
		
		// Now, advance time and do the same, seeing the despawn of the orc but not the cow.
		context = ContextBuilder.build()
			.tick(startTick + (CreatureEntity.MILLIS_UNTIL_NO_ACTION_DESPAWN / context.millisPerTick))
			.lookups(previousBlockLookUp, previousEntityLookUp, null)
			.fixedRandom(2)
			.finish()
		;
		didTakeAction = CreatureLogic.didTakeSpecialActions(context
				, EntityCollection.fromMaps(Map.of(), Map.of(cow.id(), cow, orc.id(), orc))
				, mutableCow
		);
		Assert.assertFalse(didTakeAction);
		Assert.assertFalse(mutableCow.shouldTakeActionInTick);
		Assert.assertEquals((byte)40, mutableCow.newHealth);
		didTakeAction = CreatureLogic.didTakeSpecialActions(context
				, EntityCollection.fromMaps(Map.of(), Map.of(cow.id(), cow, orc.id(), orc))
				, mutableOrc
		);
		Assert.assertTrue(didTakeAction);
		Assert.assertFalse(mutableCow.shouldTakeActionInTick);
		Assert.assertEquals((byte)0,mutableOrc.newHealth);
	}

	@Test
	public void enterLoveMode()
	{
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		CreatureEntity cow = CreatureEntity.create(assigner.next(), COW, EntityLocation.zero(), 0L);
		MutableCreature mutable = MutableCreature.existing(cow);
		CreatureLogic.applyItemToCreature(WHEAT, mutable, 1000L);
		Assert.assertTrue(((ExtensionLivestock.LivestockData)mutable.newExtendedData).breeding().inLoveMode());
		Assert.assertTrue(mutable.shouldTakeActionInTick);
	}

	@Test
	public void sendImpregnate()
	{
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		EntityLocation fatherLocation = new EntityLocation(0.8f, 0.0f, 0.0f);
		CreatureEntity father = CreatureEntity.create(assigner.next(), COW, fatherLocation, 0L);
		EntityLocation motherLocation = EntityLocation.zero();
		CreatureEntity mother = CreatureEntity.create(assigner.next(), COW, motherLocation, 0L);
		// Start with them both in a love mode.
		MutableCreature mutable = MutableCreature.existing(father);
		mutable.movementPlan = new NearToTarget(mother.id(), mother.location());
		mutable.newExtendedData = new ExtensionLivestock.LivestockData(new CommonBreedingLogic.Data(true, null, 0L));
		father = mutable.freeze();
		mutable = MutableCreature.existing(mother);
		mutable.movementPlan = new NearToTarget(father.id(), father.location());
		mutable.newExtendedData = new ExtensionLivestock.LivestockData(new CommonBreedingLogic.Data(true, null, 0L));
		mother = mutable.freeze();
		Map<Integer, CreatureEntity> creatures = new HashMap<>();
		creatures.put(father.id(), father);
		creatures.put(mother.id(), mother);
		
		int[] targetId = new int[1];
		IEntityAction<?>[] message = new IEntityAction<?>[1];
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		TickProcessingContext context = ContextBuilder.build()
			.sinks(null, new TickProcessingContext.IChangeSink() {
				@Override
				public boolean next(int targetEntityId, IEntityAction<IMutablePlayerEntity> change)
				{
					throw new AssertionError();
				}
				@Override
				public boolean future(int targetEntityId, IEntityAction<IMutablePlayerEntity> change, long millisToDelay)
				{
					throw new AssertionError();
				}
				@Override
				public boolean creature(int targetCreatureId, IEntityAction<MutableCreature> change)
				{
					Assert.assertEquals(0, targetId[0]);
					Assert.assertNull(message[0]);
					targetId[0] = targetCreatureId;
					message[0] = change;
					return true;
				}
				@Override
				public boolean passive(int targetPassiveId, IPassiveAction action)
				{
					throw new AssertionError();
				}
			})
			.lookups(previousBlockLookUp, new LazyEntityIndex(Map.of(), creatures), null)
			.fixedRandom(2)
			.finish()
		;
		
		// We should see the father sending a message
		mutable = MutableCreature.existing(father);
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context
				, EntityCollection.fromMaps(Map.of(), creatures)
				, mutable
		);
		Assert.assertTrue(didTakeAction);
		Assert.assertFalse(mutable.shouldTakeActionInTick);
		Assert.assertEquals(mother.id(), targetId[0]);
		targetId[0] = 0;
		Assert.assertTrue(message[0] instanceof EntityActionImpregnateCreature);
		message[0] = null;
		father = mutable.freeze();
		creatures.put(father.id(), father);
		
		// The mother should not take any action since they are waiting for the father.
		mutable = MutableCreature.existing(mother);
		didTakeAction = CreatureLogic.didTakeSpecialActions(context
				, EntityCollection.fromMaps(Map.of(), creatures)
				, mutable
		);
		Assert.assertFalse(didTakeAction);
		Assert.assertFalse(mutable.shouldTakeActionInTick);
		Assert.assertNull(message[0]);
		mother = mutable.freeze();
		creatures.put(mother.id(), mother);
		
		// The father should no longer be in love mode but the mother should be.
		Assert.assertFalse(((ExtensionLivestock.LivestockData)father.extendedData()).breeding().inLoveMode());
		Assert.assertTrue(((ExtensionLivestock.LivestockData)mother.extendedData()).breeding().inLoveMode());
	}

	@Test
	public void becomePregnant()
	{
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		EntityLocation fatherLocation = new EntityLocation(0.8f, 0.0f, 0.0f);
		EntityLocation motherLocation = EntityLocation.zero();
		CreatureEntity mother = CreatureEntity.create(assigner.next(), COW, motherLocation, 0L);
		MutableCreature mutable = MutableCreature.existing(mother);
		mutable.newExtendedData = new ExtensionLivestock.LivestockData(new CommonBreedingLogic.Data(true, null, 0L));
		
		long gameTimeMillis = 1000L;
		boolean didBecomePregnant = CreatureLogic.setCreaturePregnant(mutable, fatherLocation, gameTimeMillis);
		Assert.assertTrue(didBecomePregnant);
		Assert.assertTrue(mutable.shouldTakeActionInTick);
		Assert.assertFalse(((ExtensionLivestock.LivestockData)mutable.newExtendedData).breeding().inLoveMode());
		Assert.assertEquals(new EntityLocation(0.4f, 0.0f, 0.0f), ((ExtensionLivestock.LivestockData)mutable.newExtendedData).breeding().offspringLocation());
		Assert.assertEquals(gameTimeMillis + CommonBreedingLogic.MILLIS_BREEDING_COOLDOWN, ((ExtensionLivestock.LivestockData)mutable.newExtendedData).breeding().breedingReadyMillis());
	}

	@Test
	public void spawnOffspring()
	{
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		EntityLocation offspringLocation = new EntityLocation(0.4f, 0.0f, 0.0f);
		EntityLocation motherLocation = EntityLocation.zero();
		CreatureEntity mother = CreatureEntity.create(assigner.next(), COW, motherLocation, 0L);
		MutableCreature mutable = MutableCreature.existing(mother);
		mutable.newExtendedData = new ExtensionLivestock.LivestockData(new CommonBreedingLogic.Data(false, offspringLocation, 0L));
		
		CreatureEntity[] offspring = new CreatureEntity[1];
		TickProcessingContext.ICreatureSpawner creatureSpawner = (EntityType type, EntityLocation location) -> {
			Assert.assertNull(offspring[0]);
			offspring[0] = CreatureEntity.create(assigner.next(), type, location, 0L);
		};
		TickProcessingContext context = ContextBuilder.build()
			.spawner(creatureSpawner)
			.fixedRandom(2)
			.finish()
		;
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context
				, EntityCollection.fromMaps(Map.of(), Map.of(mother.id(), mother))
				, mutable
		);
		Assert.assertTrue(didTakeAction);
		Assert.assertFalse(mutable.shouldTakeActionInTick);
		Assert.assertNull(((ExtensionLivestock.LivestockData)mutable.newExtendedData).breeding().offspringLocation());
		Assert.assertEquals(offspringLocation, offspring[0].location());
	}

	@Test
	public void startTarget()
	{
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		EntityLocation location = new EntityLocation(4.0f, 0.0f, 1.0f);
		MutableEntity mutable = MutableEntity.createForTest(1);
		mutable.newLocation = location;
		Entity player = mutable.freeze();
		EntityLocation orcLocation = new EntityLocation(0.0f, 0.0f, 1.0f);
		CreatureEntity orc = CreatureEntity.create(assigner.next(), ORC, orcLocation, 0L);
		
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		_PairEntityIndex previousEntityLookUp = new _PairEntityIndex(player, orc);
		long millisPerTick = 100L;
		TickProcessingContext context = ContextBuilder.build()
			.millisPerTick(millisPerTick)
			.tick(CreatureMovementHelpers.MINIMUM_MILLIS_TO_ACTION / millisPerTick)
			.lookups(previousBlockLookUp, previousEntityLookUp, null)
			.fixedRandom(2)
			.finish()
		;
		MutableCreature mutableOrc = MutableCreature.existing(orc);
		EntityCollection collection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(orc.id(), orc));
		CreatureLogic.createOrUpdatePathFinding(context, collection, mutableOrc);
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context, collection, mutableOrc);
		Assert.assertFalse(didTakeAction);
		IEntityAction<MutableCreature> action = CreatureLogic.planNextAction(context
			, mutableOrc
		);
		Assert.assertNotNull(action);
		DirectWithDistantTarget plan = (DirectWithDistantTarget) mutableOrc.movementPlan;
		Assert.assertEquals(player.id(), mutableOrc.movementPlan.targetEntityId());
		Assert.assertEquals(player.location(), plan.test_getTargetPreviousLocation());
		Assert.assertEquals(player.location(), plan.test_getDirectLocation());
	}

	@Test
	public void sendAttack()
	{
		long attackCooldownMillis = ORC.actionCooldownMillis();
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		EntityLocation location = new EntityLocation(1.3f, 0.0f, 1.0f);
		MutableEntity mutable = MutableEntity.createForTest(1);
		mutable.newLocation = location;
		Entity player = mutable.freeze();
		EntityLocation orcLocation = new EntityLocation(0.0f, 0.0f, 1.0f);
		CreatureEntity orc = CreatureEntity.create(assigner.next(), ORC, orcLocation, 0L);
		
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		_PairEntityIndex previousEntityLookUp = new _PairEntityIndex(player, orc);
		List<IEntityAction<IMutablePlayerEntity>> outChanges = new ArrayList<>();
		TickProcessingContext.IChangeSink changeSink = new TickProcessingContext.IChangeSink() {
			@Override
			public boolean next(int targetEntityId, IEntityAction<IMutablePlayerEntity> change)
			{
				Assert.assertEquals(player.id(), targetEntityId);
				outChanges.add(change);
				return true;
			}
			@Override
			public boolean future(int targetEntityId, IEntityAction<IMutablePlayerEntity> change, long millisToDelay)
			{
				throw new AssertionError();
			}
			@Override
			public boolean creature(int targetCreatureId, IEntityAction<MutableCreature> change)
			{
				throw new AssertionError();
			}
			@Override
			public boolean passive(int targetPassiveId, IPassiveAction action)
			{
				throw new AssertionError();
			}
		};
		long millisPerTick = 100L;
		TickProcessingContext context = ContextBuilder.build()
			.millisPerTick(millisPerTick)
			.tick(CreatureMovementHelpers.MINIMUM_MILLIS_TO_ACTION / millisPerTick)
			.sinks(null, changeSink)
			.lookups(previousBlockLookUp, previousEntityLookUp, null)
			.fixedRandom(2)
			.finish()
		;
		
		// Start with the orc targeting the player.
		MutableCreature mutableOrc = MutableCreature.existing(orc);
		mutableOrc.movementPlan = new DirectWithTarget(player.id(), player.location());
		
		// The first attempt to attack should fail since we are still out of range.
		EntityCollection collection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(orc.id(), orc));
		CreatureLogic.createOrUpdatePathFinding(context, collection, mutableOrc);
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context, collection, mutableOrc);
		Assert.assertFalse(didTakeAction);
		IEntityAction<MutableCreature> action = CreatureLogic.planNextAction(context
			, mutableOrc
		);
		// We will try to walk toward them still.
		Assert.assertNotNull(action);
		DirectWithTarget plan = (DirectWithTarget) mutableOrc.movementPlan;
		Assert.assertEquals(player.id(), mutableOrc.movementPlan.targetEntityId());
		Assert.assertEquals(player.location().getBlockLocation(), plan.test_getTargetPreviousLocation().getBlockLocation());
		Assert.assertEquals(context.currentTickTimeMillis + ORC.actionCooldownMillis(), mutableOrc.nextActionMillis);
		
		// Update the player to be close enough.
		Assert.assertTrue(action.applyChange(context, mutableOrc));
		// Also, update our next action millis so we can try.
		mutableOrc.nextActionMillis = context.currentTickTimeMillis;
		
		// Now, allow it to perform the attack.
		collection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(orc.id(), orc));
		CreatureLogic.createOrUpdatePathFinding(context, collection, mutableOrc);
		didTakeAction = CreatureLogic.didTakeSpecialActions(context, collection, mutableOrc);
		Assert.assertTrue(didTakeAction);
		Assert.assertEquals(player.id(), mutableOrc.movementPlan.targetEntityId());
		Assert.assertEquals(context.currentTickTimeMillis + attackCooldownMillis, mutableOrc.nextActionMillis);
		Assert.assertEquals(2, outChanges.size());
		Assert.assertTrue(outChanges.get(0) instanceof EntityActionTakeDamageFromEntity);
		Assert.assertTrue(outChanges.get(1) instanceof EntityActionNudge);
		outChanges.clear();
		
		// A second attack on the following tick should fail since we are on cooldown.
		collection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(orc.id(), orc));
		CreatureLogic.createOrUpdatePathFinding(context, collection, mutableOrc);
		didTakeAction = CreatureLogic.didTakeSpecialActions(context, collection, mutableOrc);
		Assert.assertFalse(didTakeAction);
		Assert.assertEquals(player.id(), mutableOrc.movementPlan.targetEntityId());
		Assert.assertEquals(0, outChanges.size());
		
		// But will work if we advance tick number further.
		context = ContextBuilder.build()
			.tick(context.currentTick + attackCooldownMillis / context.millisPerTick)
			.sinks(null, changeSink)
			.lookups(previousBlockLookUp, previousEntityLookUp, null)
			.fixedRandom(2)
			.finish()
		;
		collection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(orc.id(), orc));
		CreatureLogic.createOrUpdatePathFinding(context, collection, mutableOrc);
		didTakeAction = CreatureLogic.didTakeSpecialActions(context, collection, mutableOrc);
		Assert.assertTrue(didTakeAction);
		Assert.assertEquals(player.id(), mutableOrc.movementPlan.targetEntityId());
		Assert.assertEquals(2, outChanges.size());
		Assert.assertTrue(outChanges.get(0) instanceof EntityActionTakeDamageFromEntity);
		Assert.assertTrue(outChanges.get(1) instanceof EntityActionNudge);
	}

	@Test
	public void targetChangeWithDistance()
	{
		// Show how a cow responds to targeting a player as they move around.
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		EntityLocation location = new EntityLocation(4.0f, 0.0f, 1.0f);
		MutableEntity mutablePlayer = MutableEntity.createForTest(1);
		mutablePlayer.newLocation = location;
		mutablePlayer.newInventory.addAllItems(WHEAT, 1);
		mutablePlayer.slotManager.setSelectedKey(1);
		Entity player = mutablePlayer.freeze();
		EntityLocation cowLocation = new EntityLocation(0.0f, 0.0f, 1.0f);
		CreatureEntity cow = CreatureEntity.create(assigner.next(), COW, cowLocation, 0L);
		MutableCreature mutableCow = MutableCreature.existing(cow);
		
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		Map<Integer, MinimalEntity> entities = new HashMap<>();
		_MinimalEntityIndex previousEntityLookUp = new _MinimalEntityIndex(entities);
		TickProcessingContext context = ContextBuilder.build()
			.tick(1000L)
			.lookups(previousBlockLookUp, previousEntityLookUp, null)
			.fixedRandom(2)
			.finish()
		;
		
		// Acquire target.
		entities.put(player.id(), MinimalEntity.fromEntity(player));
		entities.put(cow.id(), MinimalEntity.fromCreature(cow));
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(cow.id(), cow));
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableCow);
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableCow);
		Assert.assertFalse(didTakeAction);
		DirectWithDistantTarget plan0 = (DirectWithDistantTarget) mutableCow.movementPlan;
		Assert.assertEquals(player.id(), mutableCow.movementPlan.targetEntityId());
		Assert.assertEquals(player.location(), plan0.test_getTargetPreviousLocation());
		Assert.assertEquals(player.location(), plan0.test_getDirectLocation());
		
		// Move close.
		mutablePlayer.newLocation = new EntityLocation(0.8f, 0.0f, 1.0f);
		player = mutablePlayer.freeze();
		entities.put(player.id(), MinimalEntity.fromEntity(player));
		cow = mutableCow.freeze();
		entities.put(cow.id(), MinimalEntity.fromCreature(cow));
		entityCollection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(cow.id(), cow));
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableCow);
		didTakeAction = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableCow);
		Assert.assertFalse(didTakeAction);
		PlanWithTarget plan1 = (PlanWithTarget) mutableCow.movementPlan;
		Assert.assertEquals(player.id(), mutableCow.movementPlan.targetEntityId());
		Assert.assertEquals(player.location(), plan1.test_getTargetPreviousLocation());
		Assert.assertEquals(1, plan1.test_getFullPlan().size());
		Assert.assertEquals(PathLocation.forEntityBase(player.location()), plan1.test_getFullPlan().get(0));
		
		// Move far.
		mutablePlayer.newLocation = new EntityLocation(5.0f, 0.0f, 1.0f);
		player = mutablePlayer.freeze();
		entities.put(player.id(), MinimalEntity.fromEntity(player));
		cow = mutableCow.freeze();
		entities.put(cow.id(), MinimalEntity.fromCreature(cow));
		entityCollection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(cow.id(), cow));
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableCow);
		didTakeAction = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableCow);
		Assert.assertFalse(didTakeAction);
		DirectWithDistantTarget plan2 = (DirectWithDistantTarget) mutableCow.movementPlan;
		Assert.assertEquals(player.id(), mutableCow.movementPlan.targetEntityId());
		Assert.assertEquals(player.location(), plan2.test_getTargetPreviousLocation());
		Assert.assertEquals(player.location(), plan2.test_getDirectLocation());
		
		// Switch out wheat.
		mutablePlayer.slotManager.setSelectedKey(Entity.NO_SELECTION);
		player = mutablePlayer.freeze();
		entities.put(player.id(), MinimalEntity.fromEntity(player));
		cow = mutableCow.freeze();
		entities.put(cow.id(), MinimalEntity.fromCreature(cow));
		entityCollection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(cow.id(), cow));
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableCow);
		didTakeAction = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableCow);
		Assert.assertFalse(didTakeAction);
		Assert.assertNull(mutableCow.movementPlan);
	}

	@Test
	public void closeBug()
	{
		// A test related to a bug where a hostile mob would get "stuck" just out of range of the player.
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(-1, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		EntityLocation location = new EntityLocation(-16.0f, 7.0f, 1.0f);
		int entityId = 1;
		MutableEntity mutablePlayer = MutableEntity.createForTest(entityId);
		mutablePlayer.newLocation = location;
		Entity player = mutablePlayer.freeze();
		EntityLocation orcLocation = new EntityLocation(-16.99f, 7.99f, 1.0f);
		CreatureEntity orc = CreatureEntity.create(assigner.next(), ORC, orcLocation, 0L);
		MutableCreature mutableOrc = MutableCreature.existing(orc);
		
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		Map<Integer, MinimalEntity> entities = new HashMap<>();
		_MinimalEntityIndex previousEntityLookUp = new _MinimalEntityIndex(entities);
		TickProcessingContext context = ContextBuilder.build()
			.tick(1000L)
			.lookups(previousBlockLookUp, previousEntityLookUp, null)
			.fixedRandom(2)
			.finish()
		;
		
		// In the bug, the orc had the entity as a target but no movement plan.
		mutableOrc.movementPlan = new DirectWithTarget(entityId, location);
		entities.put(player.id(), MinimalEntity.fromEntity(player));
		entities.put(orc.id(), MinimalEntity.fromCreature(orc));
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context
			, EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(orc.id(), orc))
			, mutableOrc
		);
		
		// Since they are out of range, they should have taken no action and, since they are in the same block, produced no full path to move.
		Assert.assertFalse(didTakeAction);
		DirectWithTarget plan = (DirectWithTarget) mutableOrc.movementPlan;
		Assert.assertEquals(player.id(), mutableOrc.movementPlan.targetEntityId());
		Assert.assertNotNull(plan.test_getTargetPreviousLocation());
		
		// Now, if we try to move, we should see them move toward the target, even though there is no planned path.
		IEntityAction<MutableCreature> change = CreatureLogic.planNextAction(context, mutableOrc);
		Assert.assertEquals("SimpleMove(WALKING), by 0.14, -0.14, Sub: null", change.toString());
		plan = (DirectWithTarget) mutableOrc.movementPlan;
		Assert.assertEquals(player.id(), mutableOrc.movementPlan.targetEntityId());
		Assert.assertNotNull(plan.test_getTargetPreviousLocation());
		
		// This should apply cleanly.
		boolean didApply = change.applyChange(context, mutableOrc);
		Assert.assertTrue(didApply);
		Assert.assertEquals(new EntityLocation(-16.85f, 7.85f, 1.0f), mutableOrc.newLocation);
	}

	@Test
	public void swimUpWhenSinking()
	{
		// Show that we swim correctly when sinking.
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		_setLayer(input, (byte)1, "op.stone");
		AbsoluteLocation waterLocation = new AbsoluteLocation(5, 5, 1);
		short waterSourceNumber = ENV.items.getItemById("op.water_source").number();
		input.setData15(AspectRegistry.BLOCK, waterLocation.getBlockAddress(), waterSourceNumber);
		input.setData15(AspectRegistry.BLOCK, waterLocation.getRelative(0, 1, 0).getBlockAddress(), waterSourceNumber);
		input.setData15(AspectRegistry.BLOCK, waterLocation.getRelative(1, 0, 0).getBlockAddress(), waterSourceNumber);
		input.setData15(AspectRegistry.BLOCK, waterLocation.getRelative(1, 1, 0).getBlockAddress(), waterSourceNumber);
		
		EntityLocation startLocation = new EntityLocation(5.0f, 5.0f, 1.4f);
		EntityLocation startVelocity = new EntityLocation(0.0f, 0.0f, -2.17f);
		CreatureEntity cow = CreatureEntity.create(assigner.next(), COW, startLocation, 0L);
		MutableCreature mutable = MutableCreature.existing(cow);
		mutable.newVelocity = startVelocity;
		PathLocation waterPath = PathLocation.test_raw(waterLocation, 0, 0, 0);
		mutable.movementPlan = new PlanNoTarget(List.of(waterPath.getRelative(0, 0, 1), waterPath.getRelative(-1, 0, 1))
			, EntityActionSimpleMove.Intensity.IDLE_CREATURE
		);
		
		TickProcessingContext context = ContextBuilder.build()
			.lookups(ContextBuilder.buildSingleFetcher(input), null, null)
			.fixedRandom(2)
			.finish()
		;
		
		// Make sure that the movement is correct.
		IEntityAction<MutableCreature> change = CreatureLogic.planNextAction(context, mutable);
		Assert.assertTrue(change.applyChange(context, mutable));
		Assert.assertEquals(new EntityLocation(5.0f, 5.0f, 1.54f), mutable.newLocation);
		Assert.assertEquals(new EntityLocation(0.0f, 0.0f, 1.37f), mutable.newVelocity);
	}

	@Test
	public void findBreedableTarget()
	{
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		EntityLocation fatherLocation = new EntityLocation(4.0f, 0.0f, 0.0f);
		CreatureEntity father = CreatureEntity.create(assigner.next(), COW, fatherLocation, 0L);
		EntityLocation motherLocation = EntityLocation.zero();
		CreatureEntity mother = CreatureEntity.create(assigner.next(), COW, motherLocation, 0L);
		EntityLocation orcLocation = new EntityLocation(2.0f, 0.0f, 0.0f);
		CreatureEntity orc = CreatureEntity.create(assigner.next(), ORC, orcLocation, 0L);
		
		// Start with them both in a love mode but not yet targeting each other.
		MutableCreature mutable = MutableCreature.existing(father);
		mutable.newExtendedData = new ExtensionLivestock.LivestockData(new CommonBreedingLogic.Data(true, null, 0L));
		father = mutable.freeze();
		mutable = MutableCreature.existing(mother);
		mutable.newExtendedData = new ExtensionLivestock.LivestockData(new CommonBreedingLogic.Data(true, null, 0L));
		mother = mutable.freeze();
		Map<Integer, CreatureEntity> creatures = new HashMap<>();
		creatures.put(father.id(), father);
		creatures.put(mother.id(), mother);
		creatures.put(orc.id(), orc);
		
		TickProcessingContext context = ContextBuilder.build()
			.tick(1000L)
			.sinks(null, new TickProcessingContext.IChangeSink() {
				@Override
				public boolean next(int targetEntityId, IEntityAction<IMutablePlayerEntity> change)
				{
					throw new AssertionError();
				}
				@Override
				public boolean future(int targetEntityId, IEntityAction<IMutablePlayerEntity> change, long millisToDelay)
				{
					throw new AssertionError();
				}
				@Override
				public boolean creature(int targetCreatureId, IEntityAction<MutableCreature> change)
				{
					throw new AssertionError();
				}
				@Override
				public boolean passive(int targetPassiveId, IPassiveAction action)
				{
					throw new AssertionError();
				}
			})
			.lookups(ContextBuilder.buildSingleFetcher(input)
				, new LazyEntityIndex(Map.of(), creatures)
				, null)
			.fixedRandom(2)
			.finish()
		;
		
		// We should see them target each other.
		mutable = MutableCreature.existing(father);
		EntityCollection collection = EntityCollection.fromMaps(Map.of(), creatures);
		CreatureLogic.createOrUpdatePathFinding(context, collection, mutable);
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context, collection, mutable);
		Assert.assertFalse(didTakeAction);
		Assert.assertEquals(mother.id(), mutable.movementPlan.targetEntityId());
		
		mutable = MutableCreature.existing(mother);
		CreatureLogic.createOrUpdatePathFinding(context, collection, mutable);
		didTakeAction = CreatureLogic.didTakeSpecialActions(context, collection, mutable);
		Assert.assertFalse(didTakeAction);
		Assert.assertEquals(father.id(), mutable.movementPlan.targetEntityId());
	}

	@Test
	public void breedingTimeout()
	{
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		CreatureEntity cow = CreatureEntity.create(assigner.next(), COW, EntityLocation.zero(), 0L);
		MutableCreature mutable = MutableCreature.existing(cow);
		long nextReadyMillis = 2000L;
		mutable.newExtendedData = new ExtensionLivestock.LivestockData(new CommonBreedingLogic.Data(false, null, nextReadyMillis));
		Assert.assertFalse(CreatureLogic.applyItemToCreature(WHEAT, mutable, nextReadyMillis - 1L));
		Assert.assertFalse(((ExtensionLivestock.LivestockData)mutable.newExtendedData).breeding().inLoveMode());
		Assert.assertTrue(CreatureLogic.applyItemToCreature(WHEAT, mutable, nextReadyMillis));
		Assert.assertTrue(((ExtensionLivestock.LivestockData)mutable.newExtendedData).breeding().inLoveMode());
	}

	@Test
	public void calfGrowsUp()
	{
		// Show how a calf grows into an adult.
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		EntityLocation cowLocation = new EntityLocation(0.0f, 0.0f, 1.0f);
		CreatureEntity cow = CreatureEntity.create(assigner.next(), COW_BABY, cowLocation, 0L);
		MutableCreature mutableCow = MutableCreature.existing(cow);
		
		TickProcessingContext context = ContextBuilder.build()
				.tick(ExtensionLivestockBaby.MILLIS_TO_MATURITY / ContextBuilder.DEFAULT_MILLIS_PER_TICK)
				.fixedRandom(0)
				.finish()
		;
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context
				, EntityCollection.emptyCollection()
				, mutableCow
		);
		Assert.assertTrue(didTakeAction);
		CreatureEntity output = mutableCow.freeze();
		Assert.assertEquals(COW, output.type());
		Assert.assertTrue(output.extendedData() instanceof ExtensionLivestock.LivestockData);
	}

	@Test
	public void rangedAttack()
	{
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		EntityLocation playerLocation = new EntityLocation(4.5f, 0.0f, 1.0f);
		MutableEntity mutable = MutableEntity.createForTest(1);
		mutable.newLocation = playerLocation;
		Entity player = mutable.freeze();
		EntityType skeletonType = ENV.creatures.getTypeById("op.skeleton");
		long attackCooldownMillis = skeletonType.actionCooldownMillis();
		EntityLocation skeletonLocation = new EntityLocation(0.0f, 0.0f, 1.0f);
		CreatureEntity skeleton = CreatureEntity.create(assigner.next(), skeletonType, skeletonLocation, 0L);
		
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		_PairEntityIndex previousEntityLookUp = new _PairEntityIndex(player, skeleton);
		long millisPerTick = 100L;
		PassiveEntity[] out = new PassiveEntity[1];
		TickProcessingContext.IPassiveSpawner passiveSpawner = (PassiveType type, EntityLocation location, EntityLocation velocity, Object extendedData) -> {
			Assert.assertNull(out[0]);
			out[0] = new PassiveEntity(1
				, type
				, location
				, velocity
				, extendedData
				, 1000L
			);
		};
		TickProcessingContext context = ContextBuilder.build()
			.millisPerTick(millisPerTick)
			.tick(attackCooldownMillis / millisPerTick)
			.lookups(previousBlockLookUp, previousEntityLookUp, null)
			.passive(passiveSpawner)
			.fixedRandom(2)
			.finish()
		;
		
		// Start with the skeleton targeting the player.
		MutableCreature mutableSkeleton = MutableCreature.existing(skeleton);
		mutableSkeleton.movementPlan = new NearToTarget(player.id(), player.location());
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context
			, EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(skeleton.id(), skeleton))
			, mutableSkeleton
		);
		// They should attack since they are ranged.
		Assert.assertTrue(didTakeAction);
		Assert.assertEquals(player.id(), mutableSkeleton.movementPlan.targetEntityId());
		Assert.assertEquals(context.currentTickTimeMillis + attackCooldownMillis, mutableSkeleton.nextActionMillis);
		Assert.assertNotNull(out[0]);
		Assert.assertEquals(PassiveType.PROJECTILE_ARROW, out[0].type());
		Assert.assertEquals(new EntityLocation(0.3f, 0.3f, 2.62f), out[0].location());
		Assert.assertEquals(new EntityLocation(24.75f, -0.56f, -3.46f), out[0].velocity());
		out[0] = null;
		
		// A second attack on the following tick should fail since we are on cooldown.
		long previousTickTime = context.currentTickTimeMillis;
		context = ContextBuilder.build()
			.tick(context.currentTick + 1L)
			.lookups(previousBlockLookUp, previousEntityLookUp, null)
			.passive(passiveSpawner)
			.fixedRandom(2)
			.finish()
		;
		didTakeAction = CreatureLogic.didTakeSpecialActions(context
			, EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(skeleton.id(), skeleton))
			, mutableSkeleton
		);
		Assert.assertFalse(didTakeAction);
		Assert.assertEquals(player.id(), mutableSkeleton.movementPlan.targetEntityId());
		Assert.assertEquals(previousTickTime + attackCooldownMillis, mutableSkeleton.nextActionMillis);
		Assert.assertNull(out[0]);
		
		// But will work if we advance tick number further.
		context = ContextBuilder.build()
			.tick(context.currentTick + attackCooldownMillis / context.millisPerTick)
			.lookups(previousBlockLookUp, previousEntityLookUp, null)
			.passive(passiveSpawner)
			.fixedRandom(2)
			.finish()
		;
		didTakeAction = CreatureLogic.didTakeSpecialActions(context
			, EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(skeleton.id(), skeleton))
			, mutableSkeleton
		);
		Assert.assertTrue(didTakeAction);
		Assert.assertEquals(player.id(), mutableSkeleton.movementPlan.targetEntityId());
		Assert.assertEquals(context.currentTickTimeMillis + attackCooldownMillis, mutableSkeleton.nextActionMillis);
		Assert.assertNotNull(out[0]);
		Assert.assertEquals(PassiveType.PROJECTILE_ARROW, out[0].type());
		Assert.assertEquals(new EntityLocation(0.3f, 0.3f, 2.62f), out[0].location());
		Assert.assertEquals(new EntityLocation(24.75f, -0.56f, -3.46f), out[0].velocity());
	}

	@Test
	public void calfTarget()
	{
		// The calf should never target anything so make sure that is correct and is correctly treated.
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		EntityLocation calfLocation = new EntityLocation(0.0f, 0.0f, 1.0f);
		EntityLocation cowLocation = new EntityLocation(1.0f, 0.0f, 1.0f);
		EntityLocation orcLocation = new EntityLocation(0.0f, 1.0f, 1.0f);
		EntityLocation playerLocation = new EntityLocation(1.0f, 1.0f, 1.0f);
		CreatureEntity calf = CreatureEntity.create(assigner.next(), COW_BABY, calfLocation, 0L);
		CreatureEntity cow = CreatureEntity.create(assigner.next(), COW, cowLocation, 0L);
		CreatureEntity orc= CreatureEntity.create(assigner.next(), ORC, orcLocation, 0L);
		MutableEntity mutable = MutableEntity.createForTest(1);
		mutable.newLocation = playerLocation;
		Entity player = mutable.freeze();
		EntityCollection collection = EntityCollection.fromMaps(Map.of(
			1, player
		), Map.of(
			calf.id(), calf
			, cow.id(), cow
			, orc.id(), orc
		));
		
		TickProcessingContext context = ContextBuilder.build()
			.tick(1000L)
			.lookups(previousBlockLookUp, null, null)
			.fixedRandom(2)
			.finish()
		;
		MutableCreature mutableCalf = MutableCreature.existing(calf);
		// We should take no action and not set any kind of target.
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context
			, collection
			, mutableCalf
		);
		Assert.assertFalse(didTakeAction);
		Assert.assertNull(mutableCalf.movementPlan);
		// Run this again to make sure we didn't change state which caused confusion.
		didTakeAction = CreatureLogic.didTakeSpecialActions(context
			, collection
			, mutableCalf
		);
		Assert.assertFalse(didTakeAction);
		CreatureEntity output = mutableCalf.freeze();
		Assert.assertEquals(COW_BABY, output.type());
		Assert.assertTrue(output.extendedData() instanceof ExtensionLivestockBaby.BabyData);
	}

	@Test
	public void standingInViscosityChange()
	{
		// Show that we correctly plan the next action when partially standing in a block which changes viscosity.
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		AbsoluteLocation waterLocation = new AbsoluteLocation(5, 4, 1);
		short waterSourceNumber = ENV.items.getItemById("op.water_source").number();
		input.setData15(AspectRegistry.BLOCK, waterLocation.getBlockAddress(), waterSourceNumber);
		
		EntityLocation startLocation = new EntityLocation(4.7f, 4.99f, 1.0f);
		CreatureEntity cow = CreatureEntity.create(assigner.next(), COW, startLocation, 0L);
		MutableCreature mutable = MutableCreature.existing(cow);
		mutable.movementPlan = new PlanNoTarget(List.of(PathLocation.test_raw(new AbsoluteLocation(4, 5, 1), 1, 0, 0))
			, EntityActionSimpleMove.Intensity.IDLE_CREATURE
		);
		
		TickProcessingContext context = ContextBuilder.build()
			.lookups(ContextBuilder.buildSingleFetcher(input), null, null)
			.fixedRandom(2)
			.finish()
		;
		
		// Make sure that the movement is correct.
		IEntityAction<MutableCreature> change = CreatureLogic.planNextAction(context, mutable);
		Assert.assertEquals("SimpleMove(IDLE_CREATURE), by 0.00, 0.05, Sub: null", change.toString());
		Assert.assertTrue(change.applyChange(context, mutable));
		Assert.assertEquals(new EntityLocation(4.7f, 5.02f, 1.0f), mutable.newLocation);
		Assert.assertEquals(EntityLocation.zero(), mutable.newVelocity);
	}

	@Test
	public void suddenlyInSolidBlock()
	{
		// Show that we correctly handle the case where we have a plan but are suddenly in a solid block (like sand falling or a player placing a block at a racy time).
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		AbsoluteLocation blockLocation = new AbsoluteLocation(2, 3, 1);
		short blockNumber = ENV.items.getItemById("op.stone").number();
		input.setData15(AspectRegistry.BLOCK, blockLocation.getBlockAddress(), blockNumber);
		
		EntityLocation startLocation = new EntityLocation(2.79f, 3.01f, 1.0f);
		CreatureEntity cow = CreatureEntity.create(assigner.next(), COW, startLocation, 0L);
		MutableCreature mutable = MutableCreature.existing(cow);
		PathLocation pathBase = PathLocation.test_raw(new AbsoluteLocation(2, 3, 1), 0, 0, 0);
		mutable.movementPlan = new PlanNoTarget(List.of(pathBase, pathBase.getRelative(1, 0, 0))
			, EntityActionSimpleMove.Intensity.IDLE_CREATURE
		);
		
		TickProcessingContext context = ContextBuilder.build()
			.lookups(ContextBuilder.buildSingleFetcher(input), null, null)
			.fixedRandom(2)
			.finish()
		;
		
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(), Map.of(cow.id(), cow));
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutable);
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutable);
		Assert.assertFalse(didTakeAction);
		Assert.assertNull(mutable.movementPlan);
		
		// We should detect that we are intersecting with a solid block, clear our plan, and take no action.
		IEntityAction<MutableCreature> change = CreatureLogic.planNextAction(context, mutable);
		Assert.assertNull(change);
		Assert.assertNull(mutable.movementPlan);
	}

	@Test
	public void partialUnload()
	{
		// Show that we correctly handle the case where we have a plan to follow but a cuboid the entity stradles has unloaded.
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		
		EntityLocation startLocation = new EntityLocation(30.9f, 0.0f, 1.0f);
		CreatureEntity cow = CreatureEntity.create(assigner.next(), COW, startLocation, 0L);
		MutableCreature mutable = MutableCreature.existing(cow);
		PathLocation pathBase = PathLocation.test_raw(new AbsoluteLocation(30, 0, 1), 0, 0, 0);
		mutable.movementPlan = new PlanNoTarget(List.of(pathBase, pathBase.getRelative(1, 0, 0))
			, EntityActionSimpleMove.Intensity.IDLE_CREATURE
		);
		
		TickProcessingContext context = ContextBuilder.build()
			.lookups(ContextBuilder.buildSingleFetcher(input), null, null)
			.fixedRandom(2)
			.finish()
		;
		
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(), Map.of(cow.id(), cow));
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutable);
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutable);
		Assert.assertFalse(didTakeAction);
		Assert.assertNull(mutable.movementPlan);
		
		// We should detect that we are intersecting with a solid block, clear our plan, and take no action.
		IEntityAction<MutableCreature> change = CreatureLogic.planNextAction(context, mutable);
		Assert.assertNull(change);
		Assert.assertNull(mutable.movementPlan);
	}

	@Test
	public void trackUnreachableTarget()
	{
		// Show that we handle the case where a target we are tracking becomes unreachable.
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		EntityLocation playerLocation = new EntityLocation(4.0f, 4.0f, 4.0f);
		EntityLocation orcLocation = new EntityLocation(0.0f, 0.0f, 1.0f);
		
		short blockNumber = ENV.items.getItemById("op.stone").number();
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		input.setData15(AspectRegistry.BLOCK, playerLocation.getBlockLocation().getRelative(0, 0, -1).getBlockAddress(), blockNumber);
		input.setData15(AspectRegistry.BLOCK, orcLocation.getBlockLocation().getRelative(0, 0, -1).getBlockAddress(), blockNumber);
		
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		MutableEntity mutable = MutableEntity.createForTest(1);
		mutable.newLocation = playerLocation;
		Entity player = mutable.freeze();
		CreatureEntity orc = CreatureEntity.create(assigner.next(), ORC, orcLocation, 0L);
		
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		_PairEntityIndex previousEntityLookUp = new _PairEntityIndex(player, orc);
		long millisPerTick = 100L;
		TickProcessingContext context = ContextBuilder.build()
			.millisPerTick(millisPerTick)
			.tick(CreatureMovementHelpers.MINIMUM_MILLIS_TO_ACTION / millisPerTick)
			.lookups(previousBlockLookUp, previousEntityLookUp, null)
			.fixedRandom(2)
			.finish()
		;
		MutableCreature mutableOrc = MutableCreature.existing(orc);
		mutableOrc.movementPlan = new PlanWithTarget(List.of(PathLocation.forEntityBase(orcLocation).getRelative(1, 0, 0))
			, player.id()
			, playerLocation.getRelative(1.0f, 0.0f, 0.0f)
		);
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(orc.id(), orc));
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableOrc);
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableOrc);
		
		// They should have taken no action but dropped the tracking since the target is unreachable.
		Assert.assertFalse(didTakeAction);
		Assert.assertNull(mutableOrc.movementPlan);
	}

	@Test
	public void updateMovementPlanWithTarget()
	{
		// Show how we handle updates to a movement plan when there is a target:  Unchanged, moved, despawned.
		EntityLocation playerLocation = new EntityLocation(2.0f, 1.0f, 1.0f);
		EntityLocation movedPlayerLocation = playerLocation.getRelative(0.1f, 1.1f, 0.0f);
		EntityLocation orcLocation = new EntityLocation(0.0f, 0.0f, 1.0f);
		AbsoluteLocation orcStartLocation = orcLocation.getBlockLocation();
		
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		
		// Put an obstacle in the way to avoid the path being changed to direct.
		short stoneNumber = ENV.items.getItemById("op.stone").number();
		input.setData15(AspectRegistry.BLOCK, orcStartLocation.getRelative(1, 1, 0).getBlockAddress(), stoneNumber);
		
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		MutableEntity mutable = MutableEntity.createForTest(1);
		mutable.newLocation = playerLocation;
		Entity player = mutable.freeze();
		mutable.newLocation = movedPlayerLocation;
		Entity movedPlayer = mutable.freeze();
		CreatureEntity orc = CreatureEntity.create(assigner.next(), ORC, orcLocation, 0L);
		
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		
		// If the player did NOT move - change nothing.
		MutableCreature mutableOrc = MutableCreature.existing(orc);
		PathLocation pathBase = PathLocation.forEntityBase(orcLocation);
		mutableOrc.movementPlan = new PlanWithTarget(List.of(pathBase.getRelative(1, 0, 0)
				, pathBase.getRelative(2, 0, 0)
				, pathBase.getRelative(2, 1, 0)
				, pathBase.getRelative(2, 2, 0)
				, pathBase.getRelative(3, 2, 0)
				, pathBase.getRelative(4, 2, 0)
			)
			, player.id()
			, playerLocation
		);
		TickProcessingContext context = ContextBuilder.build()
			.lookups(previousBlockLookUp, new _PairEntityIndex(player, orc), null)
			.fixedRandom(2)
			.finish()
		;
		CreatureLogic.createOrUpdatePathFinding(context
			, EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(orc.id(), orc))
			, mutableOrc
		);
		PlanWithTarget plan = (PlanWithTarget) mutableOrc.movementPlan;
		Assert.assertEquals(6, plan.test_getFullPlan().size());
		Assert.assertEquals(player.id(), mutableOrc.movementPlan.targetEntityId());
		Assert.assertEquals(playerLocation, plan.test_getTargetPreviousLocation());
		
		// If the player DID move - change path.
		mutableOrc = MutableCreature.existing(orc);
		mutableOrc.movementPlan = new PlanWithTarget(List.of(pathBase.getRelative(1, 0, 0)
				, pathBase.getRelative(2, 0, 0)
				, pathBase.getRelative(2, 1, 0)
				, pathBase.getRelative(2, 2, 0)
				, pathBase.getRelative(3, 2, 0)
				, pathBase.getRelative(4, 2, 0)
			)
			, player.id()
			, playerLocation
		);
		context = ContextBuilder.build()
			.lookups(previousBlockLookUp, new _PairEntityIndex(movedPlayer, orc), null)
			.fixedRandom(2)
			.finish()
		;
		CreatureLogic.createOrUpdatePathFinding(context
			, EntityCollection.fromMaps(Map.of(player.id(), movedPlayer), Map.of(orc.id(), orc))
			, mutableOrc
		);
		plan = (PlanWithTarget) mutableOrc.movementPlan;
		Assert.assertEquals(8, plan.test_getFullPlan().size());
		Assert.assertEquals(player.id(), mutableOrc.movementPlan.targetEntityId());
		Assert.assertEquals(movedPlayerLocation, plan.test_getTargetPreviousLocation());
		
		// If the player DID disappear - clear path.
		mutableOrc = MutableCreature.existing(orc);
		mutableOrc.movementPlan = new PlanWithTarget(List.of(pathBase.getRelative(1, 0, 0)
				, pathBase.getRelative(2, 0, 0)
				, pathBase.getRelative(2, 1, 0)
				, pathBase.getRelative(2, 2, 0)
				, pathBase.getRelative(3, 2, 0)
				, pathBase.getRelative(4, 2, 0)
			)
			, player.id()
			, playerLocation
		);
		context = ContextBuilder.build()
			.lookups(previousBlockLookUp, new _PairEntityIndex(null, orc), null)
			.fixedRandom(2)
			.finish()
		;
		CreatureLogic.createOrUpdatePathFinding(context
			, EntityCollection.fromMaps(Map.of(), Map.of(orc.id(), orc))
			, mutableOrc
		);
		Assert.assertNull(mutableOrc.movementPlan);
	}

	@Test
	public void specialActionDirectTargets()
	{
		// Show how requesting a special action changes the movement plans:
		// -no change
		// -update existing plan:
		//  -target moved
		//  -enter next step (no direct)
		//  -enter next step (direct)
		// -create new plan
		EntityLocation playerLocation = new EntityLocation(3.0f, 1.0f, 1.0f);
		EntityLocation movedPlayerLocation = new EntityLocation(3.0f, 2.0f, 1.0f);
		EntityLocation elevatedPlayerLocation = playerLocation.getRelative(0.0f, 0.0f, 1.0f);
		EntityLocation orcLocation = new EntityLocation(0.0f, 0.0f, 1.0f);
		PathLocation orcStartLocation = PathLocation.forEntityBase(orcLocation);
		
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		
		MutableEntity mutable = MutableEntity.createForTest(1);
		mutable.newLocation = playerLocation;
		Entity player = mutable.freeze();
		mutable.newLocation = movedPlayerLocation;
		Entity movedPlayer = mutable.freeze();
		mutable.newLocation = elevatedPlayerLocation;
		Entity elevatedPlayer = mutable.freeze();
		CreatureEntity orc = CreatureEntity.create(-1, ORC, orcLocation, 0L);
		
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		
		// Create the movement plan for the orc to move toward the player but show that they take no special action when at distance.
		MutableCreature mutableOrc = MutableCreature.existing(orc);
		mutableOrc.movementPlan = new PlanWithTarget(List.of(orcStartLocation.getRelative(1, 0, 0)
				, orcStartLocation.getRelative(2, 0, 0)
				, orcStartLocation.getRelative(3, 0, 0)
				, orcStartLocation.getRelative(4, 0, 0)
				, orcStartLocation.getRelative(5, 0, 0)
				, orcStartLocation.getRelative(6, 0, 0)
				, orcStartLocation.getRelative(6, 1, 0)
				, orcStartLocation.getRelative(6, 2, 0)
			)
			, player.id()
			, playerLocation
		);
		TickProcessingContext context = ContextBuilder.build()
			.lookups(previousBlockLookUp, new _PairEntityIndex(player, orc), null)
			.finish()
		;
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(orc.id(), orc));
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableOrc);
		boolean didAct = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableOrc);
		Assert.assertFalse(didAct);
		PlanWithTarget plan0 = (PlanWithTarget) mutableOrc.movementPlan;
		Assert.assertEquals(8, plan0.test_getFullPlan().size());
		
		// Show that the target moved.
		mutableOrc = MutableCreature.existing(orc);
		mutableOrc.movementPlan = new PlanWithTarget(List.of(orcStartLocation.getRelative(1, 0, 0)
				, orcStartLocation.getRelative(2, 0, 0)
				, orcStartLocation.getRelative(3, 0, 0)
				, orcStartLocation.getRelative(4, 0, 0)
				, orcStartLocation.getRelative(5, 0, 0)
				, orcStartLocation.getRelative(6, 0, 0)
				, orcStartLocation.getRelative(6, 1, 0)
				, orcStartLocation.getRelative(6, 2, 0)
			)
			, player.id()
			, playerLocation
		);
		context = ContextBuilder.build()
			.lookups(previousBlockLookUp, new _PairEntityIndex(movedPlayer, orc), null)
			.finish()
		;
		entityCollection = EntityCollection.fromMaps(Map.of(movedPlayer.id(), player), Map.of(orc.id(), orc));
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableOrc);
		didAct = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableOrc);
		Assert.assertFalse(didAct);
		DirectWithDistantTarget plan1 = (DirectWithDistantTarget) mutableOrc.movementPlan;
		Assert.assertEquals(movedPlayerLocation, plan1.test_getTargetPreviousLocation());
		
		// Show that we entered the next step (no direct).
		mutableOrc = MutableCreature.existing(orc);
		mutableOrc.newLocation = new EntityLocation(0.5f, 0.0f, 1.0f);
		mutableOrc.movementPlan = new PlanWithTarget(List.of(orcStartLocation.getRelative(1, 0, 0)
				, orcStartLocation.getRelative(1, 0, 1)
				, orcStartLocation.getRelative(1, 0, 2)
				, orcStartLocation.getRelative(2, 0, 2)
				, orcStartLocation.getRelative(3, 0, 2)
				, orcStartLocation.getRelative(3, 1, 2)
				, orcStartLocation.getRelative(3, 2, 2)
				, orcStartLocation.getRelative(4, 2, 2)
				, orcStartLocation.getRelative(5, 2, 2)
				, orcStartLocation.getRelative(6, 2, 2)
			)
			, elevatedPlayer.id()
			, elevatedPlayerLocation
		);
		context = ContextBuilder.build()
			.lookups(previousBlockLookUp, new _PairEntityIndex(elevatedPlayer, orc), null)
			.finish()
		;
		entityCollection = EntityCollection.fromMaps(Map.of(elevatedPlayer.id(), elevatedPlayer), Map.of(orc.id(), orc));
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableOrc);
		didAct = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableOrc);
		Assert.assertFalse(didAct);
		PlanWithTarget plan2 = (PlanWithTarget) mutableOrc.movementPlan;
		Assert.assertEquals(9, plan2.test_getFullPlan().size());
		
		// Show that we entered the next step (direct).
		mutableOrc = MutableCreature.existing(orc);
		mutableOrc.newLocation = new EntityLocation(0.5f, 0.0f, 1.0f);
		mutableOrc.movementPlan = new PlanWithTarget(List.of(orcStartLocation.getRelative(1, 0, 0)
				, orcStartLocation.getRelative(2, 0, 0)
				, orcStartLocation.getRelative(3, 0, 0)
				, orcStartLocation.getRelative(4, 0, 0)
				, orcStartLocation.getRelative(5, 0, 0)
				, orcStartLocation.getRelative(6, 0, 0)
				, orcStartLocation.getRelative(6, 1, 0)
				, orcStartLocation.getRelative(6, 2, 0)
			)
			, player.id()
			, playerLocation
		);
		context = ContextBuilder.build()
			.lookups(previousBlockLookUp, new _PairEntityIndex(player, orc), null)
			.finish()
		;
		entityCollection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(orc.id(), orc));
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableOrc);
		didAct = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableOrc);
		Assert.assertFalse(didAct);
		DirectWithDistantTarget plan3 = (DirectWithDistantTarget) mutableOrc.movementPlan;
		Assert.assertEquals(playerLocation, plan3.test_getDirectLocation());
		
		// Create a new plan from scratch.
		mutableOrc = MutableCreature.existing(orc);
		mutableOrc.movementPlan = null;
		mutableOrc.shouldTakeActionInTick = true;
		context = ContextBuilder.build()
			.lookups(previousBlockLookUp, new _PairEntityIndex(player, orc), null)
			.finish()
		;
		entityCollection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(orc.id(), orc));
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableOrc);
		didAct = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableOrc);
		Assert.assertFalse(didAct);
		DirectWithDistantTarget plan4 = (DirectWithDistantTarget) mutableOrc.movementPlan;
		Assert.assertEquals(playerLocation, plan4.test_getTargetPreviousLocation());
	}

	@Test
	public void handleDirectChangesZLevel()
	{
		// Demonstrate that we will drop our current movement plan if we drop the expected z-level during direct pathing.
		EntityLocation playerLocation = new EntityLocation(3.0f, 1.0f, 2.2f);
		EntityLocation orcLocation = new EntityLocation(0.0f, 0.0f, 1.4f);
		
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		
		MutableEntity mutable = MutableEntity.createForTest(1);
		mutable.newLocation = playerLocation;
		Entity player = mutable.freeze();
		
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		
		// Try this for the case where there is a target.
		MutableCreature mutableOrc = MutableCreature.existing(CreatureEntity.create(-1, ORC, orcLocation, 0L));
		mutableOrc.movementPlan = new DirectWithTarget(player.id(), player.location());
		CreatureEntity orc = mutableOrc.freeze();
		TickProcessingContext context = ContextBuilder.build()
			.lookups(previousBlockLookUp, new _PairEntityIndex(player, orc), null)
			.finish()
		;
		EntityCollection collection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(orc.id(), orc));
		CreatureLogic.createOrUpdatePathFinding(context, collection, mutableOrc);
		boolean didAct = CreatureLogic.didTakeSpecialActions(context, collection, mutableOrc);
		Assert.assertFalse(didAct);
		Assert.assertNull(mutableOrc.movementPlan);
	}

	@Test
	public void villagersIdle()
	{
		// Show that the villager types will ignore nearby players and just make idle movements.
		EntityLocation playerLocation = new EntityLocation(5.0f, 5.0f, 1.0f);
		EntityLocation villagerLocation = playerLocation.getRelative(2.0f, 0.0f, 0.0f);
		EntityLocation villagerBabyLocation = playerLocation.getRelative(0.0f, 2.0f, 0.0f);
		
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		
		MutableEntity mutable = MutableEntity.createForTest(1);
		mutable.newLocation = playerLocation;
		Entity player = mutable.freeze();
		
		CreatureEntity villager = CreatureEntity.create(-1, VILLAGER, villagerLocation, 0L);
		CreatureEntity villagerBaby = CreatureEntity.create(-2, VILLAGER_BABY, villagerBabyLocation, 0L);
		
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		_MinimalEntityIndex previousEntityLookUp = new _MinimalEntityIndex(Map.of(player.id(), MinimalEntity.fromEntity(player)
			, villager.id(), MinimalEntity.fromCreature(villager)
			, villagerBaby.id(), MinimalEntity.fromCreature(villagerBaby)
		));
		TickProcessingContext context = ContextBuilder.build()
			.tick(100L)
			.millisPerTick(50L)
			.lookups(previousBlockLookUp, previousEntityLookUp, null)
			.fixedRandom(1)
			.finish()
		;
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(villager.id(), villager, villagerBaby.id(), villagerBaby));
		
		// Note that the villager will choose its profession on the first didTakeSpecialActions call.
		MutableCreature mutableVillager = MutableCreature.existing(villager);
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableVillager);
		boolean didAct = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableVillager);
		Assert.assertTrue(didAct);
		ExtensionVillager.Data internal = (ExtensionVillager.Data) mutableVillager.newExtendedData;
		Assert.assertEquals(ENV.trading.getProfessionById("op.baker"), internal.profession());
		Assert.assertEquals(0, internal.inventory().size());
		
		// Show basic idle movement of the villager - this is just a random destination.
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableVillager);
		didAct = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableVillager);
		Assert.assertFalse(didAct);
		DirectNoTarget plan = (DirectNoTarget) mutableVillager.movementPlan;
		Assert.assertEquals(new EntityLocation(7.0f, 6.5f, 1.0f), plan.test_getDirectLocation());
		
		IEntityAction<MutableCreature> action = CreatureLogic.planNextAction(context
			, mutableVillager
		);
		Assert.assertNotNull(action);
		
		// Show basic idle movement of the villager baby - this is just a random destination.
		MutableCreature mutableVillagerBaby = MutableCreature.existing(villagerBaby);
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableVillagerBaby);
		didAct = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableVillagerBaby);
		Assert.assertFalse(didAct);
		DirectNoTarget planBaby = (DirectNoTarget) mutableVillagerBaby.movementPlan;
		Assert.assertEquals(new EntityLocation(7.5f, 6.5f, 1.0f), planBaby.test_getDirectLocation());
		
		action = CreatureLogic.planNextAction(context
			, mutableVillagerBaby
		);
		Assert.assertNotNull(action);
	}

	@Test
	public void changeTargetAfterFeeding()
	{
		// Show that a cow changes target after being fed.
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		MutableEntity mutableEntity = MutableEntity.createWithLocation(1, new EntityLocation(3.0f, 0.0f, 0.0f), EntityLocation.zero());
		mutableEntity.newInventory.addAllItems(WHEAT, 2);
		mutableEntity.slotManager.setSelectedKey(1);
		Entity player = mutableEntity.freeze();
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(assigner.next(), COW, new EntityLocation(4.0f, 0.0f, 0.0f), 0L));
		mutable.newExtendedData = new ExtensionLivestock.LivestockData(new CommonBreedingLogic.Data(false, null, 0L));
		mutable.movementPlan = new PlanWithTarget(List.of(PathLocation.test_raw(new AbsoluteLocation(3, 0, 0), 0, 0, 0))
			, player.id()
			, player.location()
		);
		CreatureEntity cow0 = mutable.freeze();
		mutable = MutableCreature.existing(CreatureEntity.create(assigner.next(), COW, new EntityLocation(8.0f, 0.0f, 0.0f), 0L));
		mutable.newExtendedData = new ExtensionLivestock.LivestockData(new CommonBreedingLogic.Data(true, null, 0L));
		CreatureEntity cow1 = mutable.freeze();
		
		// Feed cow0 and we should see it clear its plan.
		mutable = MutableCreature.existing(cow0);
		Assert.assertTrue(CreatureLogic.applyItemToCreature(WHEAT, mutable, 0L));
		Assert.assertEquals(null, mutable.movementPlan);
		cow0 = mutable.freeze();
		
		// Create a context at the next time where we can take an action and see that they pick no target if they can't see the other cow..
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		TickProcessingContext context = ContextBuilder.build()
			.tick(10L)
			.lookups(previousBlockLookUp, null, null)
			.fixedRandom(2)
			.finish()
		;
		mutable = MutableCreature.existing(cow0);
		EntityCollection collection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(cow0.id(), cow0));
		CreatureLogic.createOrUpdatePathFinding(context, collection, mutable);
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context, collection, mutable);
		Assert.assertFalse(didTakeAction);
		Assert.assertEquals(null, mutable.movementPlan);
		
		// Try again, but this time with the other cow visible.
		context = ContextBuilder.build()
			.tick(10L)
			.lookups(previousBlockLookUp, null, null)
			.fixedRandom(2)
			.finish()
		;
		mutable = MutableCreature.existing(cow0);
		collection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(cow0.id(), cow0, cow1.id(), cow1));
		CreatureLogic.createOrUpdatePathFinding(context, collection, mutable);
		didTakeAction = CreatureLogic.didTakeSpecialActions(context, collection, mutable);
		Assert.assertFalse(didTakeAction);
		Assert.assertTrue(mutable.movementPlan instanceof DirectWithDistantTarget);
		Assert.assertEquals(cow1.id(), mutable.movementPlan.targetEntityId());
	}

	@Test
	public void showFleePathing()
	{
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, COW, new EntityLocation(4.0f, 4.0f, 0.0f), 0L));
		mutable.newExtendedData = new ExtensionLivestock.LivestockData(new CommonBreedingLogic.Data(false, null, 0L));
		CreatureEntity cow0 = mutable.freeze();
		
		// Create a context at the next time where we can take an action and see that they pick no target if they can't see the other cow..
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		TickProcessingContext context = ContextBuilder.build()
			.tick(10L)
			.lookups(previousBlockLookUp, null, null)
			.fixedRandom(2)
			.finish()
		;
		
		mutable = MutableCreature.existing(cow0);
		// We need to set the health before the vector so that it actually does make them move.
		mutable.setHealth(mutable.newHealth);
		mutable.storeInjuryVector(new EntityLocation(-0.3f, -0.2f, 1.0f));
		EntityCollection collection = EntityCollection.fromMaps(Map.of(), Map.of(cow0.id(), cow0));
		CreatureLogic.createOrUpdatePathFinding(context, collection, mutable);
		Assert.assertFalse(CreatureLogic.didTakeSpecialActions(context, collection, mutable));
		DirectNoTarget plan = (DirectNoTarget) mutable.movementPlan;
		Assert.assertEquals(new EntityLocation(3.0f, 2.5f, 0.0f), plan.test_getDirectLocation());
		Assert.assertEquals(EntityActionSimpleMove.Intensity.RUNNING, plan.test_getIntensity());
		
		mutable = MutableCreature.existing(cow0);
		mutable.setHealth(mutable.newHealth);
		mutable.storeInjuryVector(new EntityLocation(0.3f, -0.2f, 1.0f));
		CreatureLogic.createOrUpdatePathFinding(context, collection, mutable);
		Assert.assertFalse(CreatureLogic.didTakeSpecialActions(context, collection, mutable));
		plan = (DirectNoTarget) mutable.movementPlan;
		Assert.assertEquals(new EntityLocation(5.5f, 2.5f, 0.0f), plan.test_getDirectLocation());
		Assert.assertEquals(EntityActionSimpleMove.Intensity.RUNNING, plan.test_getIntensity());
	}

	@Test
	public void walkUpStairsAndSlabs()
	{
		// We will just create a stair and slab for different creatures to walk up (they will have fixed movement plans).
		AbsoluteLocation centreLocation = new AbsoluteLocation(16, 16, 1);
		AbsoluteLocation slabLocation = centreLocation.getRelative(-1, 0, 0);
		AbsoluteLocation slabStoneLocation = slabLocation.getRelative(-1, 0, 0);
		AbsoluteLocation stairLocation = centreLocation.getRelative(1, 0, 0);
		AbsoluteLocation stairStoneLocation = stairLocation.getRelative(1, 0, 0);
		CuboidAddress cuboidAddress = centreLocation.getCuboidAddress();
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		Block stone = ENV.blocks.fromItem(ENV.items.getItemById("op.stone"));
		Block slab = ENV.blocks.fromItem(ENV.items.getItemById("op.stone_brick_slab"));
		Block stair = ENV.blocks.fromItem(ENV.items.getItemById("op.stone_brick_stair"));
		CuboidGenerator.fillPlane(cuboid, (byte)0, stone);
		cuboid.setData15(AspectRegistry.BLOCK, slabLocation.getBlockAddress(), slab.item().number());
		cuboid.setData7(AspectRegistry.ORIENTATION, slabLocation.getBlockAddress(), FacingDirection.directionToByte(FacingDirection.DOWN));
		cuboid.setData15(AspectRegistry.BLOCK, slabStoneLocation.getBlockAddress(), stone.item().number());
		cuboid.setData15(AspectRegistry.BLOCK, stairLocation.getBlockAddress(), stair.item().number());
		cuboid.setData7(AspectRegistry.ORIENTATION, stairLocation.getBlockAddress(), FacingDirection.directionToByte(FacingDirection.EAST));
		cuboid.setData15(AspectRegistry.BLOCK, stairStoneLocation.getBlockAddress(), stone.item().number());
		
		// We need to create target creatures.
		Entity entity1 = MutableEntity.createWithLocation(1, slabStoneLocation.getRelative(0, 0, 1).toEntityLocation(), EntityLocation.zero()).freeze();
		Entity entity2 = MutableEntity.createWithLocation(2, stairStoneLocation.getRelative(0, 0, 1).toEntityLocation(), EntityLocation.zero()).freeze();
		EntityCollection collection = EntityCollection.fromMaps(Map.of(entity1.id(), entity1
			, entity2.id(), entity2
		), Map.of());
		
		MutableCreature mutable1 = MutableCreature.existing(CreatureEntity.create(-1, ORC, centreLocation.toEntityLocation().getRelative(0.01f, 0.01f, 0.0f), 0L));
		PathLocation start1 = PathLocation.forEntityBase(mutable1.newLocation);
		List<PathLocation> path1 = List.of(start1
			, start1.getRelative(0, 0, 1)
			, start1.getRelative(-1, 0, 1)
			, start1.getRelative(-2, 0, 1)
			, start1.getRelative(-2, 0, 2)
			, start1.getRelative(-3, 0, 2)
			, start1.getRelative(-4, 0, 2)
		);
		mutable1.movementPlan = new PlanWithTarget(path1
			, entity1.id()
			, entity1.location()
		);
		MutableCreature mutable2 = MutableCreature.existing(CreatureEntity.create(-2, ORC, centreLocation.toEntityLocation().getRelative(0.5f, 0.01f, 0.0f), 0L));
		PathLocation start2 = PathLocation.forEntityBase(mutable2.newLocation);
		List<PathLocation> path2 = List.of(start2
			, start2.getRelative(0, 0, 1)
			, start2.getRelative(1, 0, 1)
			, start2.getRelative(1, 0, 2)
			, start2.getRelative(2, 0, 2)
			, start2.getRelative(3, 0, 2)
			, start2.getRelative(4, 0, 2)
		);
		mutable2.movementPlan = new PlanWithTarget(path2
			, entity2.id()
			, entity2.location()
		);
		
		// Create a context at the next time where we can take an action and see that they pick no target if they can't see the other cow..
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(cuboid);
		TickProcessingContext.IEntitySearch entitySearch = new TickProcessingContext.IEntitySearch() {
			@Override
			public MinimalEntity getById(int id)
			{
				return MinimalEntity.fromEntity(collection.getPlayerById(id));
			}
			@Override
			public int[] findEntityIdsInRegion(EntityLocation base, EntityLocation edge)
			{
				throw new AssertionError();
			}
		};
		TickProcessingContext context = ContextBuilder.build()
			.tick(10L)
			.lookups(previousBlockLookUp, entitySearch, null)
			.fixedRandom(2)
			.finish()
		;
		
		EntityLocation[] slabWalkLocations = _collectStepLocations(context, collection, mutable1, 9);
		Assert.assertTrue(mutable1.movementPlan instanceof NearToTarget);
		Assert.assertArrayEquals(new EntityLocation[] {
			new EntityLocation(15.81f, 16.01f, 1.5f),
			new EntityLocation(15.61f, 16.01f, 1.5f),
			new EntityLocation(15.41f, 16.01f, 1.5f),
			new EntityLocation(15.21f, 16.01f, 1.5f),
			new EntityLocation(15.01f, 16.01f, 1.5f),
			new EntityLocation(14.81f, 16.01f, 2.0f),
			new EntityLocation(14.61f, 16.01f, 2.0f),
			new EntityLocation(14.41f, 16.01f, 2.0f),
			new EntityLocation(14.41f, 16.01f, 2.0f),
		}, slabWalkLocations);
		
		EntityLocation[] stairWalkLocations = _collectStepLocations(context, collection, mutable2, 7);
		Assert.assertTrue(mutable2.movementPlan instanceof NearToTarget);
		Assert.assertArrayEquals(new EntityLocation[] {
			new EntityLocation(16.7f, 16.01f, 1.5f),
			new EntityLocation(16.9f, 16.01f, 1.5f),
			new EntityLocation(17.09f, 16.01f, 1.5f),
			new EntityLocation(17.29f, 16.01f, 2.0f),
			new EntityLocation(17.49f, 16.01f, 2.0f),
			new EntityLocation(17.59f, 16.01f, 2.0f),
			new EntityLocation(17.59f, 16.01f, 2.0f),
		}, stairWalkLocations);
	}

	@Test
	public void walkDownStairsAndSlabs()
	{
		// We will just create a stair and slab for different creatures to walk down (they will have fixed movement plans).
		// Note that walking down takes more iterations than walking up since we need to wait to fall instead of instantly stepping.
		AbsoluteLocation centreLocation = new AbsoluteLocation(16, 16, 1);
		AbsoluteLocation slabLocation = centreLocation.getRelative(-1, 0, 0);
		AbsoluteLocation slabStoneLocation = slabLocation.getRelative(-1, 0, 0);
		AbsoluteLocation stairLocation = centreLocation.getRelative(1, 0, 0);
		AbsoluteLocation stairStoneLocation = stairLocation.getRelative(1, 0, 0);
		CuboidAddress cuboidAddress = centreLocation.getCuboidAddress();
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		Block stone = ENV.blocks.fromItem(ENV.items.getItemById("op.stone"));
		Block slab = ENV.blocks.fromItem(ENV.items.getItemById("op.stone_brick_slab"));
		Block stair = ENV.blocks.fromItem(ENV.items.getItemById("op.stone_brick_stair"));
		CuboidGenerator.fillPlane(cuboid, (byte)0, stone);
		cuboid.setData15(AspectRegistry.BLOCK, slabLocation.getBlockAddress(), slab.item().number());
		cuboid.setData7(AspectRegistry.ORIENTATION, slabLocation.getBlockAddress(), FacingDirection.directionToByte(FacingDirection.DOWN));
		cuboid.setData15(AspectRegistry.BLOCK, slabStoneLocation.getBlockAddress(), stone.item().number());
		cuboid.setData15(AspectRegistry.BLOCK, stairLocation.getBlockAddress(), stair.item().number());
		cuboid.setData7(AspectRegistry.ORIENTATION, stairLocation.getBlockAddress(), FacingDirection.directionToByte(FacingDirection.EAST));
		cuboid.setData15(AspectRegistry.BLOCK, stairStoneLocation.getBlockAddress(), stone.item().number());
		
		// We need to create target creatures.
		Entity targetEntity = MutableEntity.createWithLocation(1, centreLocation.toEntityLocation(), EntityLocation.zero()).freeze();
		EntityCollection collection = EntityCollection.fromMaps(Map.of(targetEntity.id(), targetEntity
		), Map.of());
		
		MutableCreature mutable1 = MutableCreature.existing(CreatureEntity.create(-1, ORC, slabStoneLocation.getRelative(0, 0, 1).toEntityLocation().getRelative(0.5f, 0.01f, 0.0f), 0L));
		PathLocation start1 = PathLocation.forEntityBase(mutable1.newLocation);
		List<PathLocation> path1 = List.of(start1
			, start1.getRelative(1, 0, 0)
			, start1.getRelative(1, 0, -1)
			, start1.getRelative(2, 0, -1)
			, start1.getRelative(3, 0, -1)
			, start1.getRelative(3, 0, -2)
			, start1.getRelative(4, 0, -2)
		);
		
		mutable1.movementPlan = new PlanWithTarget(path1
			, targetEntity.id()
			, targetEntity.location()
		);
		MutableCreature mutable2 = MutableCreature.existing(CreatureEntity.create(-2, ORC, stairStoneLocation.getRelative(0, 0, 1).toEntityLocation().getRelative(0.0f, 0.01f, 0.0f), 0L));
		PathLocation start2 = PathLocation.forEntityBase(mutable2.newLocation);
		List<PathLocation> path2 = List.of(start2
			, start2.getRelative(-1, 0, 0)
			, start2.getRelative(-2, 0, 0)
			, start2.getRelative(-2, 0, -1)
			, start2.getRelative(-3, 0, -1)
			, start2.getRelative(-3, 0, -2)
			, start2.getRelative(-4, 0, -2)
		);
		mutable2.movementPlan = new PlanWithTarget(path2
			, targetEntity.id()
			, targetEntity.location()
		);
		
		// Create a context at the next time where we can take an action and see that they pick no target if they can't see the other cow..
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(cuboid);
		TickProcessingContext.IEntitySearch entitySearch = new TickProcessingContext.IEntitySearch() {
			@Override
			public MinimalEntity getById(int id)
			{
				return MinimalEntity.fromEntity(collection.getPlayerById(id));
			}
			@Override
			public int[] findEntityIdsInRegion(EntityLocation base, EntityLocation edge)
			{
				throw new AssertionError();
			}
		};
		TickProcessingContext context = ContextBuilder.build()
			.tick(10L)
			.lookups(previousBlockLookUp, entitySearch, null)
			.fixedRandom(2)
			.finish()
		;
		
		EntityLocation[] slabWalkLocations = _collectStepLocations(context, collection, mutable1, 17);
		Assert.assertTrue(mutable1.movementPlan instanceof NearToTarget);
		Assert.assertArrayEquals(new EntityLocation[] {
			new EntityLocation(14.70f, 16.01f, 2.0f),
			new EntityLocation(14.90f, 16.01f, 2.0f),
			new EntityLocation(15.09f, 16.01f, 2.0f),
			new EntityLocation(15.09f, 16.01f, 1.9f),
			new EntityLocation(15.19f, 16.01f, 1.7f),
			new EntityLocation(15.29f, 16.01f, 1.5f),
			new EntityLocation(15.49f, 16.01f, 1.5f),
			new EntityLocation(15.59f, 16.01f, 1.5f),
			new EntityLocation(15.79f, 16.01f, 1.5f),
			new EntityLocation(15.99f, 16.01f, 1.5f),
			new EntityLocation(16.09f, 16.01f, 1.5f),
			new EntityLocation(16.09f, 16.01f, 1.4f),
			new EntityLocation(16.19f, 16.01f, 1.2f),
			new EntityLocation(16.29f, 16.01f, 1.0f),
			new EntityLocation(16.49f, 16.01f, 1.0f),
			new EntityLocation(16.59f, 16.01f, 1.0f),
			new EntityLocation(16.59f, 16.01f, 1.0f),
		}, slabWalkLocations);
		
		EntityLocation[] stairWalkLocations = _collectStepLocations(context, collection, mutable2, 14);
		Assert.assertTrue(mutable2.movementPlan instanceof NearToTarget);
		Assert.assertArrayEquals(new EntityLocation[] {
			new EntityLocation(17.8f, 16.01f, 2.0f),
			new EntityLocation(17.6f, 16.01f, 2.0f),
			new EntityLocation(17.4f, 16.01f, 2.0f),
			new EntityLocation(17.2f, 16.01f, 2.0f),
			new EntityLocation(17.0f, 16.01f, 2.0f),
			new EntityLocation(17.0f, 16.01f, 1.9f),
			new EntityLocation(16.9f, 16.01f, 1.7f),
			new EntityLocation(16.8f, 16.01f, 1.5f),
			new EntityLocation(16.6f, 16.01f, 1.5f),
			new EntityLocation(16.5f, 16.01f, 1.5f),
			new EntityLocation(16.5f, 16.01f, 1.4f),
			new EntityLocation(16.4f, 16.01f, 1.2f),
			new EntityLocation(16.3f, 16.01f, 1.0f),
			new EntityLocation(16.3f, 16.01f, 1.0f),
		}, stairWalkLocations);
	}

	@Test
	public void villagersFindDoor()
	{
		// Show that a villager will walk toward a door if there is one nearby and we set the time to mid-day.
		EntityLocation villagerLocation = new EntityLocation(6.0f, 6.0f, 1.0f);
		AbsoluteLocation doorLocation = new AbsoluteLocation(1, 10, 1);
		
		Block door = ENV.blocks.fromItem(ENV.items.getItemById("op.door"));
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		input.setData15(AspectRegistry.BLOCK, doorLocation.getBlockAddress(), door.item().number());
		input.setData7(AspectRegistry.ORIENTATION, doorLocation.getBlockAddress(), FacingDirection.directionToByte(FacingDirection.SOUTH));
		
		CreatureEntity villager = CreatureEntity.create(-1, VILLAGER, villagerLocation, 0L);
		
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		long dayTick = 3000L;
		TickProcessingContext context = ContextBuilder.build()
			.tick(dayTick)
			.millisPerTick(50L)
			.lookups(previousBlockLookUp, null, null)
			.fixedRandom(1)
			.finish()
		;
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(), Map.of(villager.id(), villager));
		
		// Note that the villager will choose its profession on the first didTakeSpecialActions call.
		MutableCreature mutableVillager = MutableCreature.existing(villager);
		// They will also select a home door and set destination on the first createOrUpdatePathFinding call.
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableVillager);
		boolean didAct = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableVillager);
		Assert.assertTrue(didAct);
		ExtensionVillager.Data data = (ExtensionVillager.Data) mutableVillager.newExtendedData;
		PlanNoTarget plan = (PlanNoTarget)mutableVillager.movementPlan;
		Assert.assertEquals(ENV.trading.getProfessionById("op.baker"), data.profession());
		Assert.assertFalse(data.hasHandledChangeToDay());
		Assert.assertEquals(doorLocation, data.homeDoorLocation());
		Assert.assertEquals(CreatureEntity.NO_TARGET_ENTITY_ID, plan.targetEntityId());
		Assert.assertEquals(doorLocation.getRelative(0, 1, 0).toEntityLocation(), plan.test_getFullPlan().get(plan.test_getFullPlan().size() - 1).getBaseLocation());
		
		// Show that we can correctly make a movement toward this door.
		IEntityAction<MutableCreature> action = CreatureLogic.planNextAction(context
			, mutableVillager
		);
		Assert.assertEquals("SimpleMove(WALKING), by -0.10, 0.00, Sub: null", action.toString());
	}

	@Test
	public void downDownBug()
	{
		// Verifies that we fixed a bug caused by taking to consecutive steps down causing an assertion failure in the new inference system.
		EntityLocation location = new EntityLocation(13.45f, 11.98f, 5.0f);
		EntityType skeleton = ENV.creatures.getTypeById("op.skeleton");
		PathLocation base = PathLocation.forEntityBase(location);
		List<PathLocation> path = List.of(base.getRelative(0, 0, -1)
			, base.getRelative(0, 0, -2)
			, base.getRelative(1, 0, -2)
		);
		
		Block stone = ENV.blocks.fromItem(ENV.items.getItemById("op.stone"));
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		CuboidGenerator.fillPlane(input, (byte)3, stone);
		
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		long dayTick = 3000L;
		TickProcessingContext context = ContextBuilder.build()
			.tick(dayTick)
			.lookups(previousBlockLookUp, null, null)
			.fixedRandom(1)
			.finish()
		;
		CreatureEntity creature = CreatureEntity.create(-1, skeleton, location, 0L);
		MutableCreature mutable = MutableCreature.existing(creature);
		mutable.movementPlan = new PlanNoTarget(path, EntityActionSimpleMove.Intensity.WALKING);
		
		IEntityAction<MutableCreature> action = mutable.movementPlan.planNextAction(context, mutable);
		Assert.assertEquals("SimpleMove(WALKING), by -0.07, -0.07, Sub: null", action.toString());
		Assert.assertTrue(mutable.movementPlan instanceof PlanNoTarget);
	}

	@Test
	public void walkAoundCorner()
	{
		// Show how we walk around the corner when we overhang the block.
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		input.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(11, 11, 1), ENV.items.getItemById("op.stone").number());
		
		float inset = VILLAGER.volume().width() + 0.01f;
		EntityLocation startLocation = new EntityLocation(11.0f - inset, 10.99f, 1.0f);
		CreatureEntity villager = CreatureEntity.create(-1, VILLAGER, startLocation, 0L);
		MutableCreature mutable = MutableCreature.existing(villager);
		PathLocation pathStart = PathLocation.forEntityBase(startLocation);
		PathLocation pathStep = pathStart.getRelative(1, 0, 0);
		mutable.movementPlan = new PlanNoTarget(List.of(pathStart, pathStep)
			, EntityActionSimpleMove.Intensity.WALKING
		);
		
		TickProcessingContext context = ContextBuilder.build()
			.lookups(ContextBuilder.buildSingleFetcher(input), null, null)
			.fixedRandom(1)
			.finish()
		;
		
		// We will take special action due to handling the late-bound profession.
		EntityCollection entityCollection = EntityCollection.emptyCollection();
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutable);
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutable);
		Assert.assertTrue(didTakeAction);
		Assert.assertEquals(1, ((PlanNoTarget)mutable.movementPlan).test_getFullPlan().size());
		
		// We should move South to get around the barrier before walking east to complete the path.
		IEntityAction<MutableCreature> change = CreatureLogic.planNextAction(context, mutable);
		Assert.assertEquals("SimpleMove(WALKING), by 0.00, -0.20, Sub: null", change.toString());
		Assert.assertEquals(1, ((PlanNoTarget)mutable.movementPlan).test_getFullPlan().size());
		
		// Apply this change and see the next one.
		Assert.assertTrue(change.applyChange(context, mutable));
		Assert.assertEquals(new EntityLocation(10.59f, 10.79f, 1.0f), mutable.newLocation);
		change = CreatureLogic.planNextAction(context, mutable);
		Assert.assertEquals("SimpleMove(WALKING), by 0.00, -0.20, Sub: null", change.toString());
		Assert.assertEquals(1, ((PlanNoTarget)mutable.movementPlan).test_getFullPlan().size());
		
		// We should now be correctly orientated to head East.
		Assert.assertTrue(change.applyChange(context, mutable));
		Assert.assertEquals(new EntityLocation(10.59f, 10.59f, 1.0f), mutable.newLocation);
		change = CreatureLogic.planNextAction(context, mutable);
		Assert.assertEquals("SimpleMove(WALKING), by 0.20, 0.00, Sub: null", change.toString());
		Assert.assertEquals(1, ((PlanNoTarget)mutable.movementPlan).test_getFullPlan().size());
		
		Assert.assertTrue(change.applyChange(context, mutable));
		Assert.assertEquals(new EntityLocation(10.79f, 10.59f, 1.0f), mutable.newLocation);
	}

	@Test
	public void villagerWalkThroughDoor()
	{
		// Set up a villager and show that it will create a plan to walk toward a door and then walk through it, using chaining.
		EntityLocation villagerLocation = new EntityLocation(12.0f, 11.0f, 1.0f);
		AbsoluteLocation doorLocation = new AbsoluteLocation(10, 10, 1);
		
		Block door = ENV.blocks.fromItem(ENV.items.getItemById("op.door"));
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		input.setData15(AspectRegistry.BLOCK, doorLocation.getBlockAddress(), door.item().number());
		input.setData7(AspectRegistry.ORIENTATION, doorLocation.getBlockAddress(), FacingDirection.directionToByte(FacingDirection.WEST));
		
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		long dayTick = 3000L;
		TickProcessingContext context = ContextBuilder.build()
			.tick(dayTick)
			.lookups(previousBlockLookUp, null, null)
			.fixedRandom(1)
			.finish()
		;
		CreatureEntity villager = CreatureEntity.create(-1, VILLAGER, villagerLocation, 0L);
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(), Map.of(villager.id(), villager));
		
		// Make the initial calls so that the profession, home door, and plan are chosen.
		MutableCreature mutableVillager = MutableCreature.existing(villager);
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableVillager);
		boolean didAct = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableVillager);
		Assert.assertTrue(didAct);
		ExtensionVillager.Data data = (ExtensionVillager.Data) mutableVillager.newExtendedData;
		DirectNoTarget plan = (DirectNoTarget)mutableVillager.movementPlan;
		
		// (we expect to see a baker and a target to walk toward the East side of the door, as that is the inside and we want to walk outside).
		Assert.assertEquals(ENV.trading.getProfessionById("op.baker"), data.profession());
		Assert.assertFalse(data.hasHandledChangeToDay());
		Assert.assertEquals(doorLocation, data.homeDoorLocation());
		Assert.assertEquals(CreatureEntity.NO_TARGET_ENTITY_ID, plan.targetEntityId());
		Assert.assertEquals(doorLocation.getRelative(1, 0, 0).toEntityLocation(), plan.test_getDirectLocation());
		
		// Show that this is just a basic walking action.
		Assert.assertEquals("SimpleMove(WALKING), by -0.14, -0.14, Sub: null", CreatureLogic.planNextAction(context, mutableVillager).toString());
		
		// Move the entity to this expected location and watch that the plan is changed into the one to move through the door.
		mutableVillager.newLocation = doorLocation.getRelative(1, 0, 0).toEntityLocation();
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableVillager);
		didAct = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableVillager);
		Assert.assertFalse(didAct);
		data = (ExtensionVillager.Data) mutableVillager.newExtendedData;
		Assert.assertTrue(mutableVillager.movementPlan instanceof PlanThroughDoor);
		Assert.assertFalse(data.hasHandledChangeToDay());
		Assert.assertEquals(doorLocation, data.homeDoorLocation());
		Assert.assertEquals(CreatureEntity.NO_TARGET_ENTITY_ID, plan.targetEntityId());
		
		// Show that this plan will try to open the door.
		Assert.assertEquals("SimpleMove(STANDING), by 0.00, 0.00, Sub: Set logic state of AbsoluteLocation[x=10, y=10, z=1] to HIGH", CreatureLogic.planNextAction(context, mutableVillager).toString());
		
		// Move us to the expended end-point and show that this plan resolved without chaining and the hasHandledChangeToDay is set.
		mutableVillager.newLocation = doorLocation.getRelative(-1, 0, 0).toEntityLocation();
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableVillager);
		didAct = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableVillager);
		Assert.assertFalse(didAct);
		data = (ExtensionVillager.Data) mutableVillager.newExtendedData;
		Assert.assertNull(mutableVillager.movementPlan);
		Assert.assertTrue(data.hasHandledChangeToDay());
		Assert.assertEquals(doorLocation, data.homeDoorLocation());
		Assert.assertEquals(CreatureEntity.NO_TARGET_ENTITY_ID, plan.targetEntityId());
	}

	@Test
	public void chickenTargetSeeds()
	{
		// Show that a chicken will target a player whether they are holding either type of seed.
		Item wheatSeed = ENV.items.getItemById("op.wheat_seed");
		Item carrotSeed = ENV.items.getItemById("op.carrot_seed");
		EntityType chickenType = ENV.creatures.getTypeById("op.chicken");
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		
		MutableEntity mutablePlayer = MutableEntity.createForTest(1);
		mutablePlayer.newLocation = new EntityLocation(10.0f, 10.0f, 1.0f);
		mutablePlayer.newInventory.addAllItems(wheatSeed, 1);
		mutablePlayer.slotManager.setSelectedKey(1);
		Entity player1 = mutablePlayer.freeze();
		
		mutablePlayer = MutableEntity.createForTest(2);
		mutablePlayer.newLocation = new EntityLocation(20.0f, 10.0f, 1.0f);
		mutablePlayer.newInventory.addAllItems(carrotSeed, 1);
		mutablePlayer.slotManager.setSelectedKey(1);
		Entity player2 = mutablePlayer.freeze();
		
		CreatureEntity chicken = CreatureEntity.create(-1, chickenType, new EntityLocation(15.0f, 10.0f, 1.0f), 0L);
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		Map<Integer, MinimalEntity> entities = new HashMap<>();
		_MinimalEntityIndex previousEntityLookUp = new _MinimalEntityIndex(entities);
		TickProcessingContext context = ContextBuilder.build()
			.tick(1000L)
			.lookups(previousBlockLookUp, previousEntityLookUp, null)
			.fixedRandom(1)
			.finish()
		;
		
		// Find the wheat target.
		entities.put(player1.id(), MinimalEntity.fromEntity(player1));
		entities.put(chicken.id(), MinimalEntity.fromCreature(chicken));
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(player1.id(), player1), Map.of(chicken.id(), chicken));
		MutableCreature mutableChicken = MutableCreature.existing(chicken);
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableChicken);
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableChicken);
		Assert.assertFalse(didTakeAction);
		DirectWithDistantTarget plan1 = (DirectWithDistantTarget) mutableChicken.movementPlan;
		Assert.assertEquals(player1.id(), mutableChicken.movementPlan.targetEntityId());
		Assert.assertEquals(player1.location(), plan1.test_getTargetPreviousLocation());
		Assert.assertEquals(player1.location(), plan1.test_getDirectLocation());
		
		// Find the carrot target.
		entities.clear();
		entities.put(player2.id(), MinimalEntity.fromEntity(player2));
		entities.put(chicken.id(), MinimalEntity.fromCreature(chicken));
		entityCollection = EntityCollection.fromMaps(Map.of(player2.id(), player2), Map.of(chicken.id(), chicken));
		mutableChicken = MutableCreature.existing(chicken);
		CreatureLogic.createOrUpdatePathFinding(context, entityCollection, mutableChicken);
		didTakeAction = CreatureLogic.didTakeSpecialActions(context, entityCollection, mutableChicken);
		Assert.assertFalse(didTakeAction);
		DirectWithDistantTarget plan2 = (DirectWithDistantTarget) mutableChicken.movementPlan;
		Assert.assertEquals(player2.id(), mutableChicken.movementPlan.targetEntityId());
		Assert.assertEquals(player2.location(), plan2.test_getTargetPreviousLocation());
		Assert.assertEquals(player2.location(), plan2.test_getDirectLocation());
	}

	@Test
	public void startTargetSpider()
	{
		// Show that a spider can target a player on flat ground.
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		_setLayer(input, (byte)0, "op.stone");
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		EntityLocation location = new EntityLocation(4.0f, 0.0f, 1.0f);
		MutableEntity mutable = MutableEntity.createForTest(1);
		mutable.newLocation = location;
		Entity player = mutable.freeze();
		CreatureEntity spider = CreatureEntity.create(assigner.next(), SPIDER, new EntityLocation(0.0f, 0.0f, 1.0f), 0L);
		
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		_PairEntityIndex previousEntityLookUp = new _PairEntityIndex(player, spider);
		long millisPerTick = 100L;
		TickProcessingContext context = ContextBuilder.build()
			.millisPerTick(millisPerTick)
			.tick(CreatureMovementHelpers.MINIMUM_MILLIS_TO_ACTION / millisPerTick)
			.lookups(previousBlockLookUp, previousEntityLookUp, null)
			.finish()
		;
		MutableCreature mutableSpider = MutableCreature.existing(spider);
		EntityCollection collection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(spider.id(), spider));
		CreatureLogic.createOrUpdatePathFinding(context, collection, mutableSpider);
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context, collection, mutableSpider);
		Assert.assertFalse(didTakeAction);
		IEntityAction<MutableCreature> action = CreatureLogic.planNextAction(context
			, mutableSpider
		);
		Assert.assertNotNull(action);
		PlanCrawlOnGround plan = (PlanCrawlOnGround) mutableSpider.movementPlan;
		Assert.assertEquals(player.id(), mutableSpider.movementPlan.targetEntityId());
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=0.79, y=0.0, z=1.0] facing EAST): followed by 7", plan.toString());
	}

	@Test
	public void startTargetSpiderWall()
	{
		// Show that a spider can target a player on top of a wall.
		CuboidAddress cuboidAddress = CuboidAddress.fromInt(0, 0, 0);
		CuboidData input = CuboidGenerator.createFilledCuboid(cuboidAddress, ENV.special.AIR);
		Block stone = ENV.blocks.fromItem(ENV.items.getItemById("op.stone"));
		CuboidGenerator.fillPlane(input, (byte)0, stone);
		input.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(4, 1, 1), stone.item().number());
		input.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(4, 1, 2), stone.item().number());
		
		CreatureIdAssigner assigner = new CreatureIdAssigner();
		EntityLocation location = new EntityLocation(4.0f, 1.0f, 3.0f);
		MutableEntity mutable = MutableEntity.createForTest(1);
		mutable.newLocation = location;
		Entity player = mutable.freeze();
		CreatureEntity spider = CreatureEntity.create(assigner.next(), SPIDER, new EntityLocation(1.0f, 1.0f, 1.0f), 0L);
		
		TickProcessingContext.IBlockFetcher previousBlockLookUp = ContextBuilder.buildSingleFetcher(input);
		_PairEntityIndex previousEntityLookUp = new _PairEntityIndex(player, spider);
		long millisPerTick = 100L;
		TickProcessingContext context = ContextBuilder.build()
			.millisPerTick(millisPerTick)
			.tick(CreatureMovementHelpers.MINIMUM_MILLIS_TO_ACTION / millisPerTick)
			.lookups(previousBlockLookUp, previousEntityLookUp, null)
			.finish()
		;
		MutableCreature mutableSpider = MutableCreature.existing(spider);
		EntityCollection collection = EntityCollection.fromMaps(Map.of(player.id(), player), Map.of(spider.id(), spider));
		CreatureLogic.createOrUpdatePathFinding(context, collection, mutableSpider);
		boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context, collection, mutableSpider);
		Assert.assertFalse(didTakeAction);
		IEntityAction<MutableCreature> action = CreatureLogic.planNextAction(context
			, mutableSpider
		);
		Assert.assertNotNull(action);
		PlanCrawlOnGround plan = (PlanCrawlOnGround) mutableSpider.movementPlan;
		Assert.assertEquals(player.id(), mutableSpider.movementPlan.targetEntityId());
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=1.79, y=1.0, z=1.0] facing EAST): followed by 9", plan.toString());
	}


	private void _setLayer(CuboidData input, byte z, String name)
	{
		Block block = ENV.blocks.fromItem(ENV.items.getItemById(name));
		CuboidGenerator.fillPlane(input, z, block);
	}

	private static CreatureEntity _updateKeepAlive(CreatureEntity original, long gameMillis)
	{
		return new CreatureEntity(original.id()
			, original.type()
			, original.location()
			, original.velocity()
			, original.yaw()
			, original.pitch()
			, original.health()
			, original.breath()
			, original.extendedData()
			
			, new Ephemeral(
				original.ephemeral().movementPlan()
				, original.ephemeral().nextMovementPlanMillis()
				, gameMillis
				, original.ephemeral().nextActionMillis()
				, original.ephemeral().nextTakeDamageMillis()
			)
		);
	}

	private static EntityLocation[] _collectStepLocations(TickProcessingContext context, EntityCollection collection, MutableCreature mutable, int stepCount)
	{
		EntityLocation[] stairWalkLocations = new EntityLocation[stepCount];
		for (int i = 0; i < stepCount; ++i)
		{
			CreatureLogic.createOrUpdatePathFinding(context, collection, mutable);
			boolean didTakeAction = CreatureLogic.didTakeSpecialActions(context, collection, mutable);
			Assert.assertFalse(didTakeAction);
			IEntityAction<MutableCreature> change = CreatureLogic.planNextAction(context, mutable);
			if (null == change)
			{
				change = new EntityActionSimpleMove<>(0.0f
					, 0.0f
					, EntityActionSimpleMove.Intensity.STANDING
					, mutable.newYaw
					, mutable.newPitch
					, null
				);
			}
			boolean didApply = change.applyChange(context, mutable);
			Assert.assertTrue(didApply);
			stairWalkLocations[i] = mutable.newLocation;
		}
		return stairWalkLocations;
	}


	private static class _MinimalEntityIndex implements TickProcessingContext.IEntitySearch
	{
		private final Map<Integer, MinimalEntity> _minimal;
		public _MinimalEntityIndex(Map<Integer, MinimalEntity> minimal)
		{
			_minimal = minimal;
		}
		@Override
		public MinimalEntity getById(int id)
		{
			return _minimal.get(id);
		}
		@Override
		public int[] findEntityIdsInRegion(EntityLocation base, EntityLocation edge)
		{
			throw new AssertionError("Not used in test");
		}
	}

	private static class _PairEntityIndex implements TickProcessingContext.IEntitySearch
	{
		private final Entity _player;
		private final CreatureEntity _creature;
		public _PairEntityIndex(Entity player, CreatureEntity creature)
		{
			_player = player;
			_creature = creature;
		}
		@Override
		public MinimalEntity getById(int id)
		{
			MinimalEntity min;
			if ((null != _player) && (id == _player.id()))
			{
				min = MinimalEntity.fromEntity(_player);
			}
			else if (id == _creature.id())
			{
				min = MinimalEntity.fromCreature(_creature);
			}
			else
			{
				throw new AssertionError();
			}
			return min;
		}
		@Override
		public int[] findEntityIdsInRegion(EntityLocation base, EntityLocation edge)
		{
			throw new AssertionError("Not used in test");
		}
	}
}
