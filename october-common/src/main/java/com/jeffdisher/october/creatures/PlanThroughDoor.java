package com.jeffdisher.october.creatures;

import com.jeffdisher.october.actions.EntityActionSimpleMove;
import com.jeffdisher.october.aspects.BlockAspect;
import com.jeffdisher.october.aspects.Environment;
import com.jeffdisher.october.aspects.FlagsAspect;
import com.jeffdisher.october.aspects.MiscConstants;
import com.jeffdisher.october.data.BlockProxy;
import com.jeffdisher.october.logic.EntityCollection;
import com.jeffdisher.october.logic.SpatialHelpers;
import com.jeffdisher.october.subactions.EntitySubActionSetBlockLogicState;
import com.jeffdisher.october.types.AbsoluteLocation;
import com.jeffdisher.october.types.Block;
import com.jeffdisher.october.types.CreatureEntity;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.MutableCreature;
import com.jeffdisher.october.types.TickProcessingContext;
import com.jeffdisher.october.utils.Assert;


/**
 * A plan to handle the complex process of walking through a door. This assumes that the creature is small enough to fit
 * through a standard door. Internally, it will open the door until it opens, then walk through it, closing it once the
 * target destination is reached, then considering itself done once the door has closed and it is in its target
 * location. The plan will clear itself from the creature's plan if the creature is in a solid block, the destination is
 * a solid block, if the door isn't a door, or if the door is out of range.
 */
public class PlanThroughDoor implements CreatureEntity.IMovementPlan
{
	private final EntityLocation _targetLocation;
	private final AbsoluteLocation _doorLocation;
	private final Block _doorBlock;

	public PlanThroughDoor(EntityLocation targetLocation, AbsoluteLocation doorLocation, Block doorBlock)
	{
		Assert.assertTrue(null != targetLocation);
		Assert.assertTrue(null != doorLocation);
		Assert.assertTrue(null != doorBlock);

		_targetLocation = targetLocation;
		_doorLocation = doorLocation;
		_doorBlock = doorBlock;
	}

	@Override
	public int targetEntityId()
	{
		return CreatureEntity.NO_TARGET_ENTITY_ID;
	}

	@Override
	public EntityActionSimpleMove<MutableCreature> planNextAction(TickProcessingContext context
		, MutableCreature mutable
		, long timeLimitMillis
	)
	{
		// We assume that the current state is valid since updateMovementPlan would have cleared us if wrong.
		// So, determine if we are opening a door, closing a door, or walking through the door.
		EntityLocation currentLocation = mutable.newLocation;
		
		// Have we reached our destination (meaning we can close the door)?
		EntityActionSimpleMove<MutableCreature> action;
		if (currentLocation.equals(_targetLocation))
		{
			// We would only have this if we hadn't closed the door yet.
			EntitySubActionSetBlockLogicState<MutableCreature> subAction = new EntitySubActionSetBlockLogicState<>(_doorLocation, false);
			action = _makeStandingMove(context, mutable, subAction);
		}
		else
		{
			// Check if the door is open (since that means we can walk).
			BlockProxy doorProxy = context.previousBlockLookUp.readBlock(_doorLocation);
			byte flags = doorProxy.getFlags();
			boolean isOpen = FlagsAspect.isSet(flags, FlagsAspect.FLAG_ACTIVE);
			
			if (isOpen)
			{
				// Walk.
				action = CreatureMovementHelpers.moveAlongDiagonalPath(context.previousBlockLookUp
					, currentLocation
					, mutable.newType
					, _targetLocation
					, timeLimitMillis
					, EntityActionSimpleMove.Intensity.WALKING
				);
				
				// If this fails, we should have given up earlier.
				Assert.assertTrue(null != action);
			}
			else
			{
				// Open the door.
				EntitySubActionSetBlockLogicState<MutableCreature> subAction = new EntitySubActionSetBlockLogicState<>(_doorLocation, true);
				action = _makeStandingMove(context, mutable, subAction);
			}
		}
		return action;
	}

	@Override
	public void updateMovementPlan(TickProcessingContext context, EntityCollection entityCollection,
		MutableCreature mutable)
	{
		// We need to make sure that we are within range of the door and, if we are at our destination, check if the door is open.
		Environment env = Environment.getShared();
		BlockProxy doorProxy = context.previousBlockLookUp.readBlock(_doorLocation);
		boolean isValid = (null != doorProxy);
		
		if (isValid)
		{
			// Make sure that the door is still a door.
			isValid = (_doorBlock == doorProxy.getBlock());
		}
		
		if (isValid)
		{
			// Make sure that the current block is not solid.
			BlockProxy currentProxy = context.previousBlockLookUp.readBlock(mutable.newLocation.getBlockLocation());
			// This must already be loaded for us to act on the creature.
			Block currentBlock = currentProxy.getBlock();
			boolean isActive = FlagsAspect.isSet(currentProxy.getFlags(), FlagsAspect.FLAG_ACTIVE);
			isValid = env.blocks.getViscosityFraction(currentBlock, isActive, false) < BlockAspect.VISOSITY_FLOAT_SOLID;
		}
		
		if (isValid)
		{
			// Make sure that the destination block is not solid.
			BlockProxy targetProxy = context.previousBlockLookUp.readBlock(_targetLocation.getBlockLocation());
			
			if (null != targetProxy)
			{
				Block targetBlock = targetProxy.getBlock();
				boolean isActive = FlagsAspect.isSet(targetProxy.getFlags(), FlagsAspect.FLAG_ACTIVE);
				isValid = env.blocks.getViscosityFraction(targetBlock, isActive, false) < BlockAspect.VISOSITY_FLOAT_SOLID;
			}
			else
			{
				isValid = false;
			}
		}
		
		if (isValid)
		{
			// Are we at our destination with the door closed?
			EntityLocation currentLocation = mutable.newLocation;
			if (currentLocation.equals(_targetLocation))
			{
				// If the door is closed, we are done.
				byte flags = doorProxy.getFlags();
				boolean isOpen = FlagsAspect.isSet(flags, FlagsAspect.FLAG_ACTIVE);
				isValid = isOpen;
			}
		}
		
		if (isValid)
		{
			// Make sure that we are within range.
			EntityLocation sourceEyeLocation = SpatialHelpers.getEntityEye(mutable);
			float distance = SpatialHelpers.distanceFromLocationToBlockSurface(sourceEyeLocation, _doorLocation);
			isValid = (distance <= MiscConstants.REACH_BLOCK);
		}
		
		if (!isValid)
		{
			// If there is anything wrong, or if we are done, just clear this.
			mutable.movementPlan = null;
		}
	}


	private static EntityActionSimpleMove<MutableCreature> _makeStandingMove(TickProcessingContext context
		, MutableCreature mutable
		, EntitySubActionSetBlockLogicState<MutableCreature> subAction
	)
	{
		return new EntityActionSimpleMove<>(0.0f
			, 0.0f
			, EntityActionSimpleMove.Intensity.STANDING
			, mutable.newYaw
			, mutable.newPitch
			, subAction
		);
	}
}
