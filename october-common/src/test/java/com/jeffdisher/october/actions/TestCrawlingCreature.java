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
