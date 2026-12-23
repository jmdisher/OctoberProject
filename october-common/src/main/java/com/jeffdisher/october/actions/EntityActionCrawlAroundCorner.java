package com.jeffdisher.october.actions;

import java.nio.ByteBuffer;

import com.jeffdisher.october.creatures.CrawlingPlanHelpers;
import com.jeffdisher.october.logic.EntityMovementHelpers;
import com.jeffdisher.october.logic.SpatialHelpers;
import com.jeffdisher.october.logic.ViscosityReader;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.EntityType;
import com.jeffdisher.october.types.EntityVolume;
import com.jeffdisher.october.types.FacingDirection;
import com.jeffdisher.october.types.IEntityAction;
import com.jeffdisher.october.types.MutableCreature;
import com.jeffdisher.october.types.TickProcessingContext;
import com.jeffdisher.october.utils.Assert;


/**
 * This is a special-case top-level movement action for crawling creatures, such as spiders.
 * It is intended to solve the problem of how a creature can climb along one side of a block and onto another, given
 * that there would be an in-between point where it is "floating" without crawling on either face of the block.
 * This actions handle the case where it switches by moving it from the very edge of one face to the very edge of the
 * next face in a single operation, so it is never "floating" away from both.
 */
public class EntityActionCrawlAroundCorner implements IEntityAction<MutableCreature>
{
	private final EntityLocation _firstBaseLocation;
	private final FacingDirection _startingStandingDirection;
	private final EntityLocation _secondBaseLocation;
	private final FacingDirection _endingStandingDirection;
	private final byte _yaw;
	private final byte _pitch;

	public EntityActionCrawlAroundCorner(EntityLocation firstBaseLocation
		, FacingDirection startingStandingDirection
		, EntityLocation secondBaseLocation
		, FacingDirection endingStandingDirection
		, byte yaw
		, byte pitch
	)
	{
		_firstBaseLocation = firstBaseLocation;
		_startingStandingDirection = startingStandingDirection;
		_secondBaseLocation = secondBaseLocation;
		_endingStandingDirection = endingStandingDirection;
		_yaw = yaw;
		_pitch = pitch;
	}

	@Override
	public boolean applyChange(TickProcessingContext context, MutableCreature newEntity)
	{
		_checkIsValid(context, newEntity);
		
		// Write-back the result.
		newEntity.newLocation = _secondBaseLocation;
		newEntity.newVelocity = EntityLocation.zero();
		newEntity.setOrientation(_yaw, _pitch);
		return true;
	}

	@Override
	public EntityActionType getType()
	{
		// These are never serialized since a creature never generates them before needing to apply them.
		throw Assert.unreachable();
	}

	@Override
	public void serializeToBuffer(ByteBuffer buffer)
	{
		// These are never serialized since a creature never generates them before needing to apply them.
		throw Assert.unreachable();
	}

	@Override
	public boolean canSaveToDisk()
	{
		// These are never serialized since a creature never generates them before needing to apply them.
		return false;
	}

	@Override
	public String toString()
	{
		return String.format("EntityActionCrawlAroundCorner: %s (%s) then %s (%s)", _firstBaseLocation, _startingStandingDirection, _secondBaseLocation, _endingStandingDirection);
	}

	public boolean isMoveValid(TickProcessingContext context, MutableCreature newEntity)
	{
		boolean isValid;
		try
		{
			_checkIsValid(context, newEntity);
			isValid = true;
		}
		catch (AssertionError e)
		{
			// Since this should be relatively rare but could hide bugs, we log that we are doing this.
			StackTraceElement topRelevantFrame = null;
			for (StackTraceElement s : e.getStackTrace())
			{
				if (s.getClassName().equals(this.getClass().getName()))
				{
					topRelevantFrame = s;
					break;
				}
			}
			System.out.printf("WARNING:  Action invalid (%s:%d)\n"
				, topRelevantFrame.getFileName()
				, topRelevantFrame.getLineNumber()
			);
			
			// We internally use the assertion to make failures more descriptive but this helper just returns true or false.
			isValid = false;
		}
		return isValid;
	}


	private void _checkIsValid(TickProcessingContext context, MutableCreature newEntity)
	{
		// We want to "slide" to the first location and then "slide" to the second, using the start/end standing directions to guide this, making sure we don't collide with anything.
		EntityType type = newEntity.newType;
		EntityVolume volume = type.volume();
		EntityLocation startLocation = newEntity.newLocation;
		
		// Crawling creatures cannot be impacted by environmental vectors or be in swimming viscosity.
		ViscosityReader reader = CrawlingPlanHelpers.readerIfMovementPossible(context.previousBlockLookUp, startLocation, volume);
		Assert.assertTrue(null != reader);
		
		// Make sure that we are on the starting surface.
		Assert.assertTrue(SpatialHelpers.isAgainstSolidFace(reader, startLocation, volume, _startingStandingDirection));
		
		// Make sure that we can move into the first location.
		_CheckNoCollisionHelper helper = new _CheckNoCollisionHelper(reader);
		EntityLocation distanceToMove = new EntityLocation(_firstBaseLocation.x() - startLocation.x()
			, _firstBaseLocation.y() - startLocation.y()
			, _firstBaseLocation.z() - startLocation.z()
		);
		EntityMovementHelpers.interactiveEntityMove(startLocation, volume, distanceToMove, helper);
		
		// Make sure that we can move into the second location.
		distanceToMove = new EntityLocation(_secondBaseLocation.x() - _firstBaseLocation.x()
			, _secondBaseLocation.y() - _firstBaseLocation.y()
			, _secondBaseLocation.z() - _firstBaseLocation.z()
		);
		EntityMovementHelpers.interactiveEntityMove(_firstBaseLocation, volume, distanceToMove, helper);
		
		// Make sure that we are on the ending surface.
		Assert.assertTrue(SpatialHelpers.isAgainstSolidFace(reader, _secondBaseLocation, volume, _endingStandingDirection));
	}


	private static class _CheckNoCollisionHelper implements EntityMovementHelpers.IInteractiveHelper
	{
		private final ViscosityReader _reader;
		
		public _CheckNoCollisionHelper(ViscosityReader reader)
		{
			_reader = reader;
		}
		@Override
		public void setLocationAndCancelVelocity(EntityLocation finalLocation, boolean cancelX, boolean cancelY, boolean cancelZ)
		{
			// We just care that we don't collide since we already know the destination.
			Assert.assertTrue(!cancelX);
			Assert.assertTrue(!cancelY);
			Assert.assertTrue(!cancelZ);
		}
		@Override
		public boolean isSolid(EntityLocation base, EntityVolume volume, boolean fromAbove)
		{
			return _reader.isSolidBlockInVolume(base, volume, fromAbove);
		}
	}
}
