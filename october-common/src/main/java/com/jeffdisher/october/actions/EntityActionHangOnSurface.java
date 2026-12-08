package com.jeffdisher.october.actions;

import java.nio.ByteBuffer;

import com.jeffdisher.october.aspects.Environment;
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
 * The "standing still" top-level action for creatures which crawl on surfaces, such as spiders.
 * Using this action, the creature will defy gravity and hang against the given "standingDirection" surface, so long as
 * it is in contact with a solid block in that direction.
 * If there is an environmental vector, it will be directly applied to the creature.
 */
public class EntityActionHangOnSurface implements IEntityAction<MutableCreature>
{
	private final FacingDirection _standingDirection;
	private final byte _yaw;
	private final byte _pitch;

	public EntityActionHangOnSurface(FacingDirection standingDirection
		, byte yaw
		, byte pitch
	)
	{
		_standingDirection = standingDirection;
		_yaw = yaw;
		_pitch = pitch;
	}

	@Override
	public boolean applyChange(TickProcessingContext context, MutableCreature newEntity)
	{
		Environment env = Environment.getShared();
		EntityType type = newEntity.newType;
		EntityVolume volume = type.volume();
		float seconds = (float)context.millisPerTick / 1000.0f;
		
		// See if we should apply environmental movement.
		ViscosityReader reader = new ViscosityReader(env, context.previousBlockLookUp);
		EntityLocation envVector = EntityMovementHelpers.getEnvironmentalVector(env, context.previousBlockLookUp, newEntity.newLocation, volume);
		if (envVector.isZero())
		{
			// No environmental movement so just check the surface.
			if (SpatialHelpers.isAgainstSolidFace(reader, newEntity.newLocation, volume, _standingDirection))
			{
				// No movement.
				newEntity.newVelocity = EntityLocation.zero();
			}
			else
			{
				// We aren't on the face so fall.
				// We will account for viscosity and existing velocity but this is otherwise a pretty simple move.
				boolean isFloating = newEntity.getType().isFloating();
				float blocksPerSecond = type.blocksPerSecond();
				EntityMovementHelpers.HighLevelMovementResult result = EntityMovementHelpers.commonMovementIdiom(reader
					, newEntity.newLocation
					, newEntity.newVelocity
					, volume
					, isFloating
					, 0.0f
					, 0.0f
					, blocksPerSecond
					, seconds
				);
				newEntity.newLocation = result.location();
				newEntity.newVelocity = result.velocity();
			}
		}
		else
		{
			// There is environmental movement so apply it as far as we can.
			_CollideHelper helper = new _CollideHelper(reader);
			EntityLocation totalDistanceToMove = envVector.makeScaledInstance(seconds);
			EntityMovementHelpers.interactiveEntityMove(newEntity.newLocation, volume, totalDistanceToMove, helper);
			newEntity.newLocation = helper.result;
			newEntity.newVelocity = envVector;
		}
		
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
		return String.format("EntityActionHangOnSurface(%s)", _standingDirection);
	}


	private static class _CollideHelper implements EntityMovementHelpers.IInteractiveHelper
	{
		private final ViscosityReader _reader;
		public EntityLocation result;
		
		public _CollideHelper(ViscosityReader reader)
		{
			_reader = reader;
		}
		@Override
		public void setLocationAndCancelVelocity(EntityLocation finalLocation, boolean cancelX, boolean cancelY, boolean cancelZ)
		{
			// We just capture where this ended up.
			this.result = finalLocation;
		}
		@Override
		public boolean isSolid(EntityLocation base, EntityVolume volume, boolean fromAbove)
		{
			return _reader.isSolidBlockInVolume(base, volume, fromAbove);
		}
	}
}
