package com.jeffdisher.october.actions;

import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import com.jeffdisher.october.aspects.AspectRegistry;
import com.jeffdisher.october.aspects.Environment;
import com.jeffdisher.october.data.CuboidData;
import com.jeffdisher.october.logic.EntityMovementHelpers;
import com.jeffdisher.october.types.AbsoluteLocation;
import com.jeffdisher.october.types.Block;
import com.jeffdisher.october.types.ContextBuilder;
import com.jeffdisher.october.types.CreatureEntity;
import com.jeffdisher.october.types.CuboidAddress;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.EntityType;
import com.jeffdisher.october.types.FacingDirection;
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
