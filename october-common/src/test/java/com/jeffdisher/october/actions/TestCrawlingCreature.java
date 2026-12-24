package com.jeffdisher.october.actions;

import java.util.List;

import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import com.jeffdisher.october.aspects.AspectRegistry;
import com.jeffdisher.october.aspects.Environment;
import com.jeffdisher.october.creatures.CrawlingPlanHelpers;
import com.jeffdisher.october.data.CuboidData;
import com.jeffdisher.october.logic.EntityCollection;
import com.jeffdisher.october.logic.EntityMovementHelpers;
import com.jeffdisher.october.pathing.CrawlingNavigator;
import com.jeffdisher.october.pathing.PathFinder;
import com.jeffdisher.october.pathing.PathLocation;
import com.jeffdisher.october.types.AbsoluteLocation;
import com.jeffdisher.october.types.Block;
import com.jeffdisher.october.types.BlockAddress;
import com.jeffdisher.october.types.ContextBuilder;
import com.jeffdisher.october.types.CreatureEntity;
import com.jeffdisher.october.types.CuboidAddress;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.EntityType;
import com.jeffdisher.october.types.FacingDirection;
import com.jeffdisher.october.types.IEntityAction;
import com.jeffdisher.october.types.MutableCreature;
import com.jeffdisher.october.types.TickProcessingContext;
import com.jeffdisher.october.utils.CuboidGenerator;


/**
 * A test suite related to actions associated with crawling creatures.
 */
public class TestCrawlingCreature
{
	private static Environment ENV;
	private static Block STONE;
	private static EntityType SPIDER;

	@BeforeClass
	public static void setup() throws Throwable
	{
		ENV = Environment.createSharedInstance();
		STONE = ENV.blocks.fromItem(ENV.items.getItemById("op.stone"));
		SPIDER = ENV.creatures.getTypeById("op.spider");
	}
	@AfterClass
	public static void tearDown()
	{
		Environment.clearSharedInstance();
	}

	@Test
	public void spiderFlags()
	{
		Assert.assertFalse(SPIDER.isFloating());
		Assert.assertTrue(SPIDER.isCrawling());
	}

	@Test
	public void crawlOnFloor()
	{
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR);
		AbsoluteLocation floorBlock = new AbsoluteLocation(1, 2, 3);
		cuboid.setData15(AspectRegistry.BLOCK, floorBlock.getBlockAddress(), STONE.item().number());
		TickProcessingContext context = _contextForCuboid(cuboid);
		
		EntityLocation base = floorBlock.toEntityLocation().getRelative(0.0f, 0.0f, 1.0f);
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, base, 1000L));
		
		float distance = ((float)context.millisPerTick / 1000.0f) * -SPIDER.blocksPerSecond();
		byte yaw = 1;
		byte pitch = 2;
		EntityActionCrawlOnSurface action = new EntityActionCrawlOnSurface(0.0f
			, distance
			, 0.0f
			, FacingDirection.DOWN
			, yaw
			, pitch
		);
		Assert.assertTrue(action.applyChange(context, mutable));
		
		Assert.assertEquals(base.getRelative(0.0f, distance, 0.0f), mutable.newLocation);
		Assert.assertEquals(yaw, mutable.newYaw);
		Assert.assertEquals(pitch, mutable.newPitch);
	}

	@Test
	public void crawlOnWall()
	{
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR);
		AbsoluteLocation floorBlock = new AbsoluteLocation(5, 6, 7);
		cuboid.setData15(AspectRegistry.BLOCK, floorBlock.getBlockAddress(), STONE.item().number());
		TickProcessingContext context = _contextForCuboid(cuboid);
		
		EntityLocation base = floorBlock.toEntityLocation().getRelative(0.0f, -SPIDER.volume().width() - EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR, 0.0f);
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, base, 1000L));
		
		float distance = ((float)context.millisPerTick / 1000.0f) * -SPIDER.blocksPerSecond();
		byte yaw = 1;
		byte pitch = 2;
		EntityActionCrawlOnSurface action = new EntityActionCrawlOnSurface(0.0f
			, 0.0f
			, distance
			, FacingDirection.NORTH
			, yaw
			, pitch
		);
		Assert.assertTrue(action.applyChange(context, mutable));
		
		Assert.assertEquals(base.getRelative(0.0f, 0.0f, distance), mutable.newLocation);
		Assert.assertEquals(yaw, mutable.newYaw);
		Assert.assertEquals(pitch, mutable.newPitch);
	}

	@Test
	public void crawlOnCeiling()
	{
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR);
		AbsoluteLocation floorBlock = new AbsoluteLocation(1, 2, 3);
		cuboid.setData15(AspectRegistry.BLOCK, floorBlock.getBlockAddress(), STONE.item().number());
		TickProcessingContext context = _contextForCuboid(cuboid);
		
		EntityLocation base = floorBlock.toEntityLocation().getRelative(0.0f, 0.0f, -SPIDER.volume().height() - EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR);
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, base, 1000L));
		
		float distance = ((float)context.millisPerTick / 1000.0f) * -SPIDER.blocksPerSecond();
		byte yaw = 1;
		byte pitch = 2;
		EntityActionCrawlOnSurface action = new EntityActionCrawlOnSurface(0.0f
			, distance
			, 0.0f
			, FacingDirection.UP
			, yaw
			, pitch
		);
		Assert.assertTrue(action.applyChange(context, mutable));
		
		Assert.assertEquals(base.getRelative(0.0f, distance, 0.0f), mutable.newLocation);
		Assert.assertEquals(yaw, mutable.newYaw);
		Assert.assertEquals(pitch, mutable.newPitch);
	}

	@Test
	public void hangFromCeiling()
	{
		// This spider should be unmoved.
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR);
		AbsoluteLocation floorBlock = new AbsoluteLocation(1, 2, 3);
		cuboid.setData15(AspectRegistry.BLOCK, floorBlock.getBlockAddress(), STONE.item().number());
		TickProcessingContext context = _contextForCuboid(cuboid);
		
		EntityLocation base = floorBlock.toEntityLocation().getRelative(0.0f, 0.0f, -SPIDER.volume().height() - EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR);
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, base, 1000L));
		
		byte yaw = 1;
		byte pitch = 2;
		EntityActionHangOnSurface action = new EntityActionHangOnSurface(FacingDirection.UP
			, yaw
			, pitch
		);
		Assert.assertTrue(action.applyChange(context, mutable));
		
		Assert.assertEquals(base, mutable.newLocation);
		Assert.assertEquals(yaw, mutable.newYaw);
		Assert.assertEquals(pitch, mutable.newPitch);
	}

	@Test
	public void hangFromMissingWall()
	{
		// We will not add the wall so the spider should fall.
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR);
		AbsoluteLocation floorBlock = new AbsoluteLocation(5, 6, 7);
		TickProcessingContext context = _contextForCuboid(cuboid);
		
		EntityLocation base = floorBlock.toEntityLocation().getRelative(0.0f, -SPIDER.volume().width() - EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR, 0.0f);
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, base, 1000L));
		
		float seconds = ((float)context.millisPerTick / 1000.0f);
		float gravityVelocity = seconds * EntityMovementHelpers.GRAVITY_CHANGE_PER_SECOND;
		float gravityDistance = seconds * gravityVelocity;
		byte yaw = 1;
		byte pitch = 2;
		EntityActionHangOnSurface action = new EntityActionHangOnSurface(FacingDirection.NORTH
			, yaw
			, pitch
		);
		Assert.assertTrue(action.applyChange(context, mutable));
		
		Assert.assertEquals(base.getRelative(0.0f, 0.0f, gravityDistance), mutable.newLocation);
		Assert.assertEquals(new EntityLocation(0.0f, 0.0f, gravityVelocity), mutable.newVelocity);
		Assert.assertEquals(yaw, mutable.newYaw);
		Assert.assertEquals(pitch, mutable.newPitch);
	}

	@Test
	public void hangOnGroundInWater()
	{
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR);
		CuboidGenerator.fillPlane(cuboid, (byte)0, STONE);
		Block waterSource = ENV.blocks.fromItem(ENV.items.getItemById("op.water_source"));
		AbsoluteLocation sourceBlock = new AbsoluteLocation(2, 2, 1);
		AbsoluteLocation flowBlock = sourceBlock.getRelative(0, 1, 0);
		cuboid.setData15(AspectRegistry.BLOCK, sourceBlock.getBlockAddress(), waterSource.item().number());
		cuboid.setData15(AspectRegistry.BLOCK, flowBlock.getBlockAddress(), waterSource.item().number());
		cuboid.setData7(AspectRegistry.BLOCK_DEFINED_BYTE, flowBlock.getBlockAddress(), (byte)1);
		TickProcessingContext context = _contextForCuboid(cuboid);
		
		EntityLocation base = sourceBlock.toEntityLocation().getRelative(0.0f, 0.5f, 0.0f);
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, base, 1000L));
		
		byte yaw = 1;
		byte pitch = 2;
		EntityActionHangOnSurface action = new EntityActionHangOnSurface(FacingDirection.DOWN
			, yaw
			, pitch
		);
		Assert.assertTrue(action.applyChange(context, mutable));
		
		Assert.assertEquals(base.getRelative(0.0f, 0.05f, 0.0f), mutable.newLocation);
		Assert.assertEquals(new EntityLocation(0.0f, 0.5f, 0.0f), mutable.newVelocity);
		Assert.assertEquals(yaw, mutable.newYaw);
		Assert.assertEquals(pitch, mutable.newPitch);
	}

	@Test
	public void crawlOntoBlock()
	{
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR);
		AbsoluteLocation floorBlock = new AbsoluteLocation(5, 6, 7);
		cuboid.setData15(AspectRegistry.BLOCK, floorBlock.getBlockAddress(), STONE.item().number());
		TickProcessingContext context = _contextForCuboid(cuboid);
		
		EntityLocation base = floorBlock.toEntityLocation().getRelative(0.0f
			, -SPIDER.volume().width() - EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR
			, 1.0f - EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR
		);
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, base, 1000L));
		
		EntityLocation firstBaseLocation = base.getRelative(0.0f, 0.0f, EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR);
		EntityLocation secondBaseLocation = firstBaseLocation.getRelative(0.0f, EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR, 0.0f);
		byte yaw = 1;
		byte pitch = 2;
		EntityActionCrawlAroundCorner action = new EntityActionCrawlAroundCorner(firstBaseLocation
			, FacingDirection.NORTH
			, secondBaseLocation
			, FacingDirection.DOWN
			, yaw
			, pitch
		);
		Assert.assertTrue(action.applyChange(context, mutable));
		
		Assert.assertEquals(secondBaseLocation, mutable.newLocation);
		Assert.assertEquals(EntityLocation.zero(), mutable.newVelocity);
		Assert.assertEquals(yaw, mutable.newYaw);
		Assert.assertEquals(pitch, mutable.newPitch);
	}

	@Test
	public void crawlUnderBlock()
	{
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR);
		AbsoluteLocation floorBlock = new AbsoluteLocation(5, 6, 7);
		cuboid.setData15(AspectRegistry.BLOCK, floorBlock.getBlockAddress(), STONE.item().number());
		TickProcessingContext context = _contextForCuboid(cuboid);
		
		EntityLocation base = floorBlock.toEntityLocation().getRelative(0.0f
			, -SPIDER.volume().width() - EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR
			, -SPIDER.volume().height()
		);
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, base, 1000L));
		
		EntityLocation firstBaseLocation = base.getRelative(0.0f, 0.0f, -EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR);
		EntityLocation secondBaseLocation = firstBaseLocation.getRelative(0.0f, EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR, 0.0f);
		byte yaw = 1;
		byte pitch = 2;
		EntityActionCrawlAroundCorner action = new EntityActionCrawlAroundCorner(firstBaseLocation
			, FacingDirection.NORTH
			, secondBaseLocation
			, FacingDirection.UP
			, yaw
			, pitch
		);
		Assert.assertTrue(action.applyChange(context, mutable));
		
		Assert.assertEquals(secondBaseLocation, mutable.newLocation);
		Assert.assertEquals(EntityLocation.zero(), mutable.newVelocity);
		Assert.assertEquals(yaw, mutable.newYaw);
		Assert.assertEquals(pitch, mutable.newPitch);
	}

	@Test
	public void crawlDownZeroBlocks()
	{
		// Show that we continue climbing down if we finish the crawl around in the only block in plan.
		EntityLocation start = new EntityLocation(5.0f, 7.0f, 1.5f - CrawlingPlanHelpers.CLIMB_AROUND_OFFSET);
		List<PathLocation> path = List.of(PathLocation.forEntityBase(start));
		
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, -1, 0), ENV.special.AIR);
		CuboidGenerator.fillPlane(cuboid, (byte)0, STONE);
		cuboid.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(5, 6, 1), STONE.item().number());
		TickProcessingContext context = _contextForCuboid(cuboid);
		EntityCollection collection = EntityCollection.emptyCollection();
		
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, start, 1000L));
		mutable.movementPlan = CrawlingPlanHelpers.buildPlan(start, SPIDER.volume().width(), path, FacingDirection.SOUTH, CreatureEntity.NO_TARGET_ENTITY_ID, null);
		Assert.assertEquals("PlanCrawlAlongWall(EntityLocation[x=5.0, y=7.0, z=1.0] on SOUTH): followed by 0", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, 7.0f, 1.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertNull(mutable.movementPlan);
	}

	@Test
	public void crawlDownAndWalk()
	{
		// Verify the sequence of events when we crawl down within a single block and continue walking.
		EntityLocation start = new EntityLocation(5.0f, 7.0f, 1.5f - CrawlingPlanHelpers.CLIMB_AROUND_OFFSET);
		List<PathLocation> path = List.of(PathLocation.forEntityBase(start)
			, PathLocation.forEntityBase(start).getRelative(1, 0, 0)
		);
		
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, -1, 0), ENV.special.AIR);
		CuboidGenerator.fillPlane(cuboid, (byte)0, STONE);
		cuboid.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(5, 6, 1), STONE.item().number());
		TickProcessingContext context = _contextForCuboid(cuboid);
		EntityCollection collection = EntityCollection.emptyCollection();
		
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, start, 1000L));
		mutable.movementPlan = CrawlingPlanHelpers.buildPlan(start, SPIDER.volume().width(), path, FacingDirection.SOUTH, CreatureEntity.NO_TARGET_ENTITY_ID, null);
		Assert.assertEquals("PlanCrawlAlongWall(EntityLocation[x=5.0, y=7.0, z=1.0] on SOUTH): followed by 1", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, 7.0f, 1.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.5, y=7.0, z=1.0] facing WEST): followed by 0", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.5f, 7.0f, 1.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertNull(mutable.movementPlan);
	}

	@Test
	public void crawlNorthAndDownIdiom()
	{
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, -1, 0), ENV.special.AIR);
		CuboidGenerator.fillPlane(cuboid, (byte)0, STONE);
		AbsoluteLocation barrier = new AbsoluteLocation(5, -5, 1);
		cuboid.setData15(AspectRegistry.BLOCK, barrier.getBlockAddress(), STONE.item().number());
		cuboid.setData15(AspectRegistry.BLOCK, barrier.getRelative(-1, 0, 0).getBlockAddress(), STONE.item().number());
		cuboid.setData15(AspectRegistry.BLOCK, barrier.getRelative(1, 0, 0).getBlockAddress(), STONE.item().number());
		TickProcessingContext context = _contextForCuboid(cuboid);
		
		EntityLocation start = new EntityLocation(5.0f, -7.0f, 1.0f);
		EntityLocation end = new EntityLocation(5.0f, -3.0f, 1.0f);
		CrawlingNavigator navigator = new CrawlingNavigator(context.previousBlockLookUp, SPIDER.volume(), 10.0f);
		List<PathLocation> path = PathFinder.findPathWithLimit(navigator, start, end);
		
		// Verify the path is what we expected.
		Assert.assertEquals(13, path.size());
		PathLocation zeroStep = PathLocation.forEntityBase(start);
		Assert.assertEquals(zeroStep, path.get(0));
		Assert.assertEquals(zeroStep.getRelative(0, 1, 0), path.get(1));
		Assert.assertEquals(zeroStep.getRelative(0, 1, 1), path.get(2));
		Assert.assertEquals(zeroStep.getRelative(0, 1, 2), path.get(3));
		Assert.assertEquals(zeroStep.getRelative(0, 2, 2), path.get(4));
		Assert.assertEquals(zeroStep.getRelative(0, 3, 2), path.get(5));
		Assert.assertEquals(zeroStep.getRelative(0, 4, 2), path.get(6));
		Assert.assertEquals(zeroStep.getRelative(0, 5, 2), path.get(7));
		Assert.assertEquals(zeroStep.getRelative(0, 6, 2), path.get(8));
		Assert.assertEquals(zeroStep.getRelative(0, 6, 1), path.get(9));
		Assert.assertEquals(zeroStep.getRelative(0, 6, 0), path.get(10));
		Assert.assertEquals(zeroStep.getRelative(0, 7, 0), path.get(11));
		Assert.assertEquals(zeroStep.getRelative(0, 8, 0), path.get(12));
		
		// Create the plan which will start our sequence.
		EntityCollection collection = EntityCollection.emptyCollection();
		CreatureEntity.IMovementPlan plan = CrawlingPlanHelpers.buildPlan(start, SPIDER.volume().width(), path, null, CreatureEntity.NO_TARGET_ENTITY_ID, null);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.0, y=-6.21, z=1.0] facing NORTH): followed by 11", plan.toString());
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, start, 1000L));
		mutable.movementPlan = plan;
		
		// We will now run this through each of its expected locations to advance through the plan.
		mutable.newLocation = new EntityLocation(5.0f, -6.21f, 1.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlAlongWall(EntityLocation[x=5.0, y=-6.21, z=1.9] on NORTH): followed by 10", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -6.21f, 1.9f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlAroundCorner(EntityLocation[x=5.0, y=-6.21, z=2.0] starting NORTH, EntityLocation[x=5.0, y=-6.11, z=2.0] ending DOWN): followed by 9", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -6.11f, 2.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.0, y=-5.71, z=2.0] facing NORTH): followed by 8", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -5.71f, 2.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.0, y=-5.21, z=2.0] facing NORTH): followed by 7", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -5.21f, 2.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.0, y=-4.71, z=2.0] facing NORTH): followed by 6", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -4.71f, 2.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.0, y=-4.21, z=2.0] facing NORTH): followed by 5", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -4.21f, 2.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.0, y=-4.1, z=2.0] facing SOUTH): followed by 5", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -4.1f, 2.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlAroundCorner(EntityLocation[x=5.0, y=-4.0, z=2.0] starting DOWN, EntityLocation[x=5.0, y=-4.0, z=1.9] ending SOUTH): followed by 3", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -4.0f, 1.9f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlAlongWall(EntityLocation[x=5.0, y=-4.0, z=1.0] on SOUTH): followed by 2", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -4.0f, 1.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.0, y=-3.21, z=1.0] facing NORTH): followed by 1", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -3.21f, 1.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.0, y=-3.0, z=1.0] facing SOUTH): followed by 0", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -3.0f, 1.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertNull(mutable.movementPlan);
	}

	@Test
	public void crawlSouthAndDownIdiom()
	{
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, -1, 0), ENV.special.AIR);
		CuboidGenerator.fillPlane(cuboid, (byte)0, STONE);
		AbsoluteLocation barrier = new AbsoluteLocation(5, -5, 1);
		cuboid.setData15(AspectRegistry.BLOCK, barrier.getBlockAddress(), STONE.item().number());
		cuboid.setData15(AspectRegistry.BLOCK, barrier.getRelative(-1, 0, 0).getBlockAddress(), STONE.item().number());
		cuboid.setData15(AspectRegistry.BLOCK, barrier.getRelative(1, 0, 0).getBlockAddress(), STONE.item().number());
		TickProcessingContext context = _contextForCuboid(cuboid);
		
		EntityLocation start = new EntityLocation(5.0f, -3.0f, 1.0f);
		EntityLocation end = new EntityLocation(5.0f, -7.0f, 1.0f);
		CrawlingNavigator navigator = new CrawlingNavigator(context.previousBlockLookUp, SPIDER.volume(), 10.0f);
		List<PathLocation> path = PathFinder.findPathWithLimit(navigator, start, end);
		
		// Verify the path is what we expected.
		Assert.assertEquals(13, path.size());
		PathLocation zeroStep = PathLocation.forEntityBase(start);
		Assert.assertEquals(zeroStep, path.get(0));
		Assert.assertEquals(zeroStep.getRelative(0, -1, 0), path.get(1));
		Assert.assertEquals(zeroStep.getRelative(0, -2, 0), path.get(2));
		Assert.assertEquals(zeroStep.getRelative(0, -2, 1), path.get(3));
		Assert.assertEquals(zeroStep.getRelative(0, -2, 2), path.get(4));
		Assert.assertEquals(zeroStep.getRelative(0, -3, 2), path.get(5));
		Assert.assertEquals(zeroStep.getRelative(0, -4, 2), path.get(6));
		Assert.assertEquals(zeroStep.getRelative(0, -5, 2), path.get(7));
		Assert.assertEquals(zeroStep.getRelative(0, -6, 2), path.get(8));
		Assert.assertEquals(zeroStep.getRelative(0, -7, 2), path.get(9));
		Assert.assertEquals(zeroStep.getRelative(0, -7, 1), path.get(10));
		Assert.assertEquals(zeroStep.getRelative(0, -7, 0), path.get(11));
		Assert.assertEquals(zeroStep.getRelative(0, -8, 0), path.get(12));
		
		// Create the plan which will start our sequence.
		EntityCollection collection = EntityCollection.emptyCollection();
		CreatureEntity.IMovementPlan plan = CrawlingPlanHelpers.buildPlan(start, SPIDER.volume().width(), path, null, CreatureEntity.NO_TARGET_ENTITY_ID, null);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.0, y=-3.5, z=1.0] facing SOUTH): followed by 11", plan.toString());
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, start, 1000L));
		mutable.movementPlan = plan;
		
		// We will now run this through each of its expected locations to advance through the plan.
		mutable.newLocation = new EntityLocation(5.0f, -3.5f, 1.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.0, y=-4.0, z=1.0] facing SOUTH): followed by 10", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -4.0f, 1.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlAlongWall(EntityLocation[x=5.0, y=-4.0, z=1.9] on SOUTH): followed by 9", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -4.0f, 1.9f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlAroundCorner(EntityLocation[x=5.0, y=-4.0, z=2.0] starting SOUTH, EntityLocation[x=5.0, y=-4.1, z=2.0] ending DOWN): followed by 7", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -4.1f, 2.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.0, y=-5.0, z=2.0] facing SOUTH): followed by 6", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -5.0f, 2.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.0, y=-5.5, z=2.0] facing SOUTH): followed by 5", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -5.5f, 2.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.0, y=-6.0, z=2.0] facing SOUTH): followed by 4", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -6.0f, 2.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.0, y=-6.11, z=2.0] facing NORTH): followed by 3", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -6.11f, 2.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlAroundCorner(EntityLocation[x=5.0, y=-6.21, z=2.0] starting DOWN, EntityLocation[x=5.0, y=-6.21, z=1.9] ending NORTH): followed by 2", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -6.21f, 1.9f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlAlongWall(EntityLocation[x=5.0, y=-6.21, z=1.0] on NORTH): followed by 1", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -6.21f, 1.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=5.0, y=-6.71, z=1.0] facing NORTH): followed by 0", mutable.movementPlan.toString());
		
		mutable.newLocation = new EntityLocation(5.0f, -6.71f, 1.0f);
		mutable.movementPlan.updateMovementPlan(context, collection, mutable);
		Assert.assertNull(mutable.movementPlan);
	}

	@Test
	public void crawlOnWallBlocked()
	{
		// Show that we clear our plan if we get blocked by a new block while climbing up a wall.
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR);
		AbsoluteLocation wallBlock = new AbsoluteLocation(5, 6, 7);
		AbsoluteLocation barrierBlock = wallBlock.getRelative(0, 1, 1);
		cuboid.setData15(AspectRegistry.BLOCK, wallBlock.getBlockAddress(), STONE.item().number());
		cuboid.setData15(AspectRegistry.BLOCK, barrierBlock.getBlockAddress(), STONE.item().number());
		TickProcessingContext context = _contextForCuboid(cuboid);
		
		EntityLocation base = wallBlock.toEntityLocation().getRelative(0.0f, 1.0f, 1.0f - SPIDER.volume().height() - EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR);
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, base, 1000L));
		PathLocation basePath = PathLocation.forEntityBase(base);
		List<PathLocation> path = List.of(basePath
			, basePath.getRelative(0, 0, 1)
			, basePath.getRelative(0, 0, 2)
			, basePath.getRelative(0, 0, 3)
			, basePath.getRelative(0, -1, 3)
		);
		mutable.movementPlan = CrawlingPlanHelpers.buildPlan(base, SPIDER.volume().width(), path, FacingDirection.SOUTH, CreatureEntity.NO_TARGET_ENTITY_ID, null);
		Assert.assertEquals("PlanCrawlAlongWall(EntityLocation[x=5.0, y=7.0, z=8.9] on SOUTH): followed by 2", mutable.movementPlan.toString());
		
		// Now, show how this fails when it tries to validate and create the action.
		mutable.movementPlan.updateMovementPlan(context, EntityCollection.emptyCollection(), mutable);
		IEntityAction<MutableCreature> action = mutable.movementPlan.planNextAction(context, mutable);
		Assert.assertNull(action);
		Assert.assertNull(mutable.movementPlan);
	}

	@Test
	public void crawlAroundCornerBlocked()
	{
		// Show that we clear our plan if we get blocked by a new block while crawling around a corner.
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR);
		AbsoluteLocation wallBlock = new AbsoluteLocation(5, 6, 7);
		AbsoluteLocation barrierBlock = wallBlock.getRelative(0, 0, 1);
		cuboid.setData15(AspectRegistry.BLOCK, wallBlock.getBlockAddress(), STONE.item().number());
		cuboid.setData15(AspectRegistry.BLOCK, barrierBlock.getBlockAddress(), STONE.item().number());
		TickProcessingContext context = _contextForCuboid(cuboid);
		
		EntityLocation base = wallBlock.toEntityLocation().getRelative(0.0f, 1.0f, 1.0f - CrawlingPlanHelpers.CLIMB_AROUND_OFFSET);
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, base, 1000L));
		PathLocation basePath = PathLocation.forEntityBase(base);
		List<PathLocation> path = List.of(basePath
			, basePath.getRelative(0, 0, 1)
			, basePath.getRelative(0, -1, 1)
		);
		mutable.movementPlan = CrawlingPlanHelpers.buildPlan(base, SPIDER.volume().width(), path, FacingDirection.SOUTH, CreatureEntity.NO_TARGET_ENTITY_ID, null);
		Assert.assertEquals("PlanCrawlAroundCorner(EntityLocation[x=5.0, y=7.0, z=8.0] starting SOUTH, EntityLocation[x=5.0, y=6.9, z=8.0] ending DOWN): followed by 0", mutable.movementPlan.toString());
		
		// Now, show how this fails when it tries to validate and create the action.
		mutable.movementPlan.updateMovementPlan(context, EntityCollection.emptyCollection(), mutable);
		IEntityAction<MutableCreature> action = mutable.movementPlan.planNextAction(context, mutable);
		Assert.assertNull(action);
		Assert.assertNull(mutable.movementPlan);
	}


	private static TickProcessingContext _contextForCuboid(CuboidData cuboid)
	{
		TickProcessingContext context = ContextBuilder.build()
			.millisPerTick(100L)
			.lookups(ContextBuilder.buildFunctionFetcher((CuboidAddress address) -> {
				return address.equals(cuboid.getCuboidAddress())
					? cuboid
					: null
				;
			}), null, null)
			.finish()
		;
		return context;
	}
}
