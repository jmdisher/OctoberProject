package com.jeffdisher.october.creatures;

import java.util.List;

import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import com.jeffdisher.october.aspects.AspectRegistry;
import com.jeffdisher.october.aspects.Environment;
import com.jeffdisher.october.data.CuboidData;
import com.jeffdisher.october.logic.EntityCollection;
import com.jeffdisher.october.pathing.PathLocation;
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


public class TestCrawlingPlanHelpers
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
	public void flatGround()
	{
		EntityLocation location = new EntityLocation(2.5f, -4.3f, 2.0f);
		PathLocation base = PathLocation.forEntityBase(location);
		List<PathLocation> path = List.of(base
			, base.getRelative(1, 0, 0)
			, base.getRelative(1, -1, 0)
			, base.getRelative(2, -1, 0)
			, base.getRelative(2, -2, 0)
		);
		
		CreatureEntity.IMovementPlan plan = CrawlingPlanHelpers.buildPlan(location, 0.2f, path, null, CreatureEntity.NO_TARGET_ENTITY_ID, null);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=3.0, y=-4.5, z=2.0] facing SOUTH): followed by 3", plan.toString());
		
		// Make sure that the plan generates an action which runs correctly.
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, -1, 0), ENV.special.AIR);
		CuboidGenerator.fillPlane(cuboid, (byte)1, STONE);
		TickProcessingContext context = ContextBuilder.build()
			.lookups(ContextBuilder.buildSingleFetcher(cuboid), null, null)
			.finish()
		;
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, location, 0L));
		EntityCollection entityCollection = EntityCollection.emptyCollection();
		plan.updateMovementPlan(context, entityCollection, mutable);
		IEntityAction<MutableCreature> action = plan.planNextAction(context, mutable);
		Assert.assertEquals("EntityActionCrawlOnSurface(DOWN): 0.09 -0.04 0.00", action.toString());
		
		Assert.assertTrue(action.applyChange(context, mutable));
		Assert.assertEquals(new EntityLocation(2.59f, -4.34f, 2.0f), mutable.newLocation);
	}

	@Test
	public void climbUp()
	{
		EntityLocation location = new EntityLocation(2.0f, -4.3f, 2.0f);
		PathLocation base = PathLocation.forEntityBase(location);
		List<PathLocation> path = List.of(base
			, base.getRelative(0, 0, 1)
			, base.getRelative(0, 0, 2)
			, base.getRelative(0, 0, 3)
			, base.getRelative(0, 0, 4)
			, base.getRelative(-1, 0, 4)
		);
		
		CreatureEntity.IMovementPlan plan = CrawlingPlanHelpers.buildPlan(location, 0.2f, path, null, CreatureEntity.NO_TARGET_ENTITY_ID, null);
		Assert.assertEquals("PlanCrawlAlongWall(EntityLocation[x=2.0, y=-4.3, z=3.9] on WEST): followed by 2", plan.toString());
		
		// Make sure that the plan generates an action which runs correctly.
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, -1, 0), ENV.special.AIR);
		cuboid.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(1, 27, 2), STONE.item().number());
		cuboid.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(1, 27, 3), STONE.item().number());
		TickProcessingContext context = ContextBuilder.build()
			.lookups(ContextBuilder.buildSingleFetcher(cuboid), null, null)
			.finish()
		;
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, location, 0L));
		EntityCollection entityCollection = EntityCollection.emptyCollection();
		plan.updateMovementPlan(context, entityCollection, mutable);
		IEntityAction<MutableCreature> action = plan.planNextAction(context, mutable);
		Assert.assertEquals("EntityActionCrawlOnSurface(WEST): 0.00 0.00 0.10", action.toString());
		
		Assert.assertTrue(action.applyChange(context, mutable));
		Assert.assertEquals(new EntityLocation(2.0f, -4.3f, 2.1f), mutable.newLocation);
	}

	@Test
	public void climbDown()
	{
		EntityLocation location = new EntityLocation(2.0f, -4.3f, 5.0f);
		PathLocation base = PathLocation.forEntityBase(location);
		List<PathLocation> path = List.of(base
			, base.getRelative(0, 0, -1)
			, base.getRelative(0, 0, -2)
			, base.getRelative(0, 0, -3)
			, base.getRelative(0, 0, -4)
		);
		
		CreatureEntity.IMovementPlan plan = CrawlingPlanHelpers.buildPlan(location, 0.2f, path, FacingDirection.WEST, CreatureEntity.NO_TARGET_ENTITY_ID, null);
		Assert.assertEquals("PlanCrawlAlongWall(EntityLocation[x=2.0, y=-4.3, z=3.0] on WEST): followed by 0", plan.toString());
		
		// Make sure that the plan generates an action which runs correctly.
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, -1, 0), ENV.special.AIR);
		cuboid.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(1, 27, 5), STONE.item().number());
		cuboid.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(1, 27, 4), STONE.item().number());
		cuboid.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(2, 27, 3), STONE.item().number());
		TickProcessingContext context = ContextBuilder.build()
			.lookups(ContextBuilder.buildSingleFetcher(cuboid), null, null)
			.finish()
		;
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, location, 0L));
		EntityCollection entityCollection = EntityCollection.emptyCollection();
		plan.updateMovementPlan(context, entityCollection, mutable);
		IEntityAction<MutableCreature> action = plan.planNextAction(context, mutable);
		Assert.assertEquals("EntityActionCrawlOnSurface(WEST): 0.00 0.00 -0.10", action.toString());
		
		Assert.assertTrue(action.applyChange(context, mutable));
		Assert.assertEquals(new EntityLocation(2.0f, -4.3f, 4.9f), mutable.newLocation);
	}

	@Test
	public void climbAround()
	{
		EntityLocation location = new EntityLocation(2.0f, -4.3f, 3.9f);
		PathLocation base = PathLocation.forEntityBase(location);
		List<PathLocation> path = List.of(base
			, base.getRelative(0, 0, 1)
			, base.getRelative(-1, 0, 1)
			, base.getRelative(-1, 1, 1)
		);
		
		CreatureEntity.IMovementPlan plan = CrawlingPlanHelpers.buildPlan(location, 0.2f, path, FacingDirection.WEST, CreatureEntity.NO_TARGET_ENTITY_ID, null);
		Assert.assertEquals("PlanCrawlAroundCorner(EntityLocation[x=2.0, y=-4.3, z=4.0] starting WEST, EntityLocation[x=1.9, y=-4.3, z=4.0] ending DOWN): followed by 1", plan.toString());
		
		// Make sure that the plan generates an action which runs correctly.
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, -1, 0), ENV.special.AIR);
		cuboid.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(1, 27, 3), STONE.item().number());
		TickProcessingContext context = ContextBuilder.build()
			.lookups(ContextBuilder.buildSingleFetcher(cuboid), null, null)
			.finish()
		;
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, location, 0L));
		EntityCollection entityCollection = EntityCollection.emptyCollection();
		plan.updateMovementPlan(context, entityCollection, mutable);
		IEntityAction<MutableCreature> action = plan.planNextAction(context, mutable);
		Assert.assertEquals("EntityActionCrawlAroundCorner: EntityLocation[x=2.0, y=-4.3, z=4.0] (WEST) then EntityLocation[x=1.9, y=-4.3, z=4.0] (DOWN)", action.toString());
		
		Assert.assertTrue(action.applyChange(context, mutable));
		Assert.assertEquals(new EntityLocation(1.9f, -4.3f, 4.0f), mutable.newLocation);
	}

	@Test
	public void finalStepOnFlat()
	{
		// Create a plan for a final step.
		EntityLocation location = new EntityLocation(2.5f, -4.3f, 2.0f);
		PathLocation base = PathLocation.forEntityBase(location);
		List<PathLocation> path = List.of(base
			, base.getRelative(1, 0, 0)
		);
		
		CreatureEntity.IMovementPlan plan = CrawlingPlanHelpers.buildPlan(location, 0.2f, path, null, CreatureEntity.NO_TARGET_ENTITY_ID, null);
		Assert.assertEquals("PlanCrawlOnGround(EntityLocation[x=3.0, y=-4.3, z=2.0] facing WEST): followed by 0", plan.toString());
		
		// Move the entity to this location and show that the update clears it.
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, location, 0L));
		mutable.movementPlan = plan;
		mutable.newLocation = new EntityLocation(3.0f, -4.3f, 2.0f);
		EntityCollection entityCollection = EntityCollection.emptyCollection();
		plan.updateMovementPlan(null, entityCollection, mutable);
		Assert.assertNull(mutable.movementPlan);
	}

	@Test
	public void climbAroundFailureCases()
	{
		// Show that the climb-around fails when there is a collision or missing surface and clears the plan.
		EntityLocation location = new EntityLocation(2.0f, 1.2f, 2.9f);
		PathLocation base = PathLocation.forEntityBase(location);
		List<PathLocation> path = List.of(base
			, base.getRelative(0, 0, 1)
			, base.getRelative(-1, 0, 1)
			, base.getRelative(-2, 0, 1)
		);
		CreatureEntity.IMovementPlan initialPlan = CrawlingPlanHelpers.buildPlan(location, 0.2f, path, FacingDirection.WEST, CreatureEntity.NO_TARGET_ENTITY_ID, null);
		Assert.assertEquals("PlanCrawlAroundCorner(EntityLocation[x=2.0, y=1.2, z=3.0] starting WEST, EntityLocation[x=1.9, y=1.2, z=3.0] ending DOWN): followed by 1", initialPlan.toString());
		EntityCollection entityCollection = EntityCollection.emptyCollection();
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, SPIDER, location, 0L));
		
		// Show what happens when the surface has been removed.
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR);
		TickProcessingContext context = ContextBuilder.build()
			.lookups(ContextBuilder.buildSingleFetcher(cuboid), null, null)
			.finish()
		;
		mutable.movementPlan = initialPlan;
		mutable.movementPlan.updateMovementPlan(context, entityCollection, mutable);
		IEntityAction<MutableCreature> action = mutable.movementPlan.planNextAction(context, mutable);
		Assert.assertNull(action);
		Assert.assertNull(mutable.movementPlan);
		
		// Show what happens when a block is put in the way.
		cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR);
		cuboid.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(1, 1, 2), STONE.item().number());
		cuboid.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(1, 1, 3), STONE.item().number());
		context = ContextBuilder.build()
			.lookups(ContextBuilder.buildSingleFetcher(cuboid), null, null)
			.finish()
		;
		mutable.movementPlan = initialPlan;
		mutable.movementPlan.updateMovementPlan(context, entityCollection, mutable);
		action = mutable.movementPlan.planNextAction(context, mutable);
		Assert.assertNull(action);
		Assert.assertNull(mutable.movementPlan);
		
		// Verify that this could work if the world allowed it.
		cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR);
		cuboid.setData15(AspectRegistry.BLOCK, BlockAddress.fromInt(1, 1, 2), STONE.item().number());
		context = ContextBuilder.build()
			.lookups(ContextBuilder.buildSingleFetcher(cuboid), null, null)
			.finish()
		;
		mutable.movementPlan = initialPlan;
		mutable.movementPlan.updateMovementPlan(context, entityCollection, mutable);
		action = mutable.movementPlan.planNextAction(context, mutable);
		Assert.assertEquals("EntityActionCrawlAroundCorner: EntityLocation[x=2.0, y=1.2, z=3.0] (WEST) then EntityLocation[x=1.9, y=1.2, z=3.0] (DOWN)", action.toString());
		Assert.assertTrue(mutable.movementPlan instanceof PlanCrawlAroundCorner);
	}
}
