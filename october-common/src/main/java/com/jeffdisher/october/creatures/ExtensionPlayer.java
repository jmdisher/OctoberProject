package com.jeffdisher.october.creatures;

import java.nio.ByteBuffer;

import com.jeffdisher.october.logic.EntityCollection;
import com.jeffdisher.october.types.CreatureEntity;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.EntityType;
import com.jeffdisher.october.types.IMutableMinimalEntity;
import com.jeffdisher.october.types.Item;
import com.jeffdisher.october.types.MinimalEntity;
import com.jeffdisher.october.types.MutableCreature;
import com.jeffdisher.october.types.TickProcessingContext;
import com.jeffdisher.october.utils.Assert;


/**
 * This is a degenerate implementation since the player only uses the extension for extended data serialization, but
 * that is currently (potentially permanently) always null.
 */
public class ExtensionPlayer implements EntityType.IExtension
{
	@Override
	public Object buildDefaultExtendedData(long gameTimeMillis)
	{
		return null;
	}

	@Override
	public Object readExtendedData(ByteBuffer buffer, long gameTimeMillis)
	{
		byte header = buffer.get();
		Assert.assertTrue((byte)0 == header);
		return null;
	}

	@Override
	public void writeExtendedData(ByteBuffer buffer, Object extendedData, long gameTimeMillis)
	{
		Assert.assertTrue(null == extendedData);
		byte header = 0;
		buffer.put(header);
	}

	@Override
	public EntityType.TargetEntity findDeliberateTarget(MutableCreature creature, TickProcessingContext context, EntityCollection entityCollection)
	{
		throw Assert.unreachable();
	}

	@Override
	public boolean isTargetValid(MutableCreature creature, EntityCollection entityCollection)
	{
		throw Assert.unreachable();
	}

	@Override
	public boolean didTakeSpecialAction(MutableCreature creature, TickProcessingContext context, EntityCollection entityCollection)
	{
		throw Assert.unreachable();
	}

	@Override
	public boolean setCreaturePregnant(MutableCreature creature, EntityLocation sireLocation, long gameTimeMillis)
	{
		throw Assert.unreachable();
	}

	@Override
	public boolean shouldDespawn(MutableCreature creature, TickProcessingContext context)
	{
		throw Assert.unreachable();
	}

	@Override
	public boolean canApplyItemToCreature(MinimalEntity creature, Item itemType, long gameTimeMillis)
	{
		throw Assert.unreachable();
	}

	@Override
	public boolean applyItemToCreature(MutableCreature creature, Item itemType, long gameTimeMillis)
	{
		throw Assert.unreachable();
	}

	@Override
	public void applyInjuryVector(IMutableMinimalEntity instance, EntityLocation vector)
	{
		// This only matters for certain types of creatures so players do nothing.
	}

	@Override
	public boolean isEquivalentPersistentExtendedData(Object extendedData1, Object extendedData2)
	{
		// Note that we will assume that a change in the instance means an actual change, since these should be copy-on-write.
		return extendedData1 == extendedData2;
	}

	@Override
	public CreatureEntity.IMovementPlan chainMovementPlan(TickProcessingContext context, MutableCreature creature)
	{
		return null;
	}
}
