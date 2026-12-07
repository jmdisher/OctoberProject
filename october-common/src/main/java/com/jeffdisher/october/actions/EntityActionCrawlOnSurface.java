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
 * The basic top-level movement action for creatures which crawl on surfaces, such as spiders.
 * Crawling will defy gravity and will move along the surface in the given "standingDirection".
 * Since instances of this action are only created immediately before being used, it has no failure modes but a few key
 * assertions:
 * -the movement must be non-zero
 * -there is no environment vector applying to the creature
 * -the creature must start pressed against the surface in "standingDirection"
 * -the creature must end pressed against the surface in "standingDirection"
 */
public class EntityActionCrawlOnSurface implements IEntityAction<MutableCreature>
{
	private final float _moveX;
	private final float _moveY;
	private final float _moveZ;
	private final FacingDirection _standingDirection;
	private final byte _yaw;
	private final byte _pitch;

	public EntityActionCrawlOnSurface(float moveX
		, float moveY
		, float moveZ
		, FacingDirection standingDirection
		, byte yaw
		, byte pitch
	)
	{
		// Make sure that we only moving in the plane allowed by standingDirection.
		switch (standingDirection)
		{
		case WEST:
		case EAST:
			Assert.assertTrue(0.0f == moveX);
			break;
		case SOUTH:
		case NORTH:
			Assert.assertTrue(0.0f == moveY);
			break;
		case DOWN:
		case UP:
			Assert.assertTrue(0.0f == moveZ);
			break;
		default:
			// This is an invalid direction for standing.
			throw Assert.unreachable();
		}
		
		_moveX = moveX;
		_moveY= moveY;
		_moveZ = moveZ;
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
		
		// Verify that the move is allowed by movement speed (since that would otherwise be usage error).
		float blockLimit = (float)context.millisPerTick * type.blocksPerSecond();
		float squareMovement = (_moveX * _moveX) + (_moveY * _moveY) + (_moveZ * _moveZ);
		Assert.assertTrue(squareMovement > 0.0f);
		Assert.assertTrue(squareMovement <= (blockLimit * blockLimit));
		
		// We must not be experiencing environmental movement.
		EntityLocation envVector = EntityMovementHelpers.getEnvironmentalVector(env, context.previousBlockLookUp, newEntity.newLocation, volume);
		Assert.assertTrue(0.0f == envVector.x());
		Assert.assertTrue(0.0f == envVector.y());
		Assert.assertTrue(0.0f == envVector.z());
		
		// Make sure that we are on the requested surface.
		ViscosityReader reader = new ViscosityReader(env, context.previousBlockLookUp);
		Assert.assertTrue(SpatialHelpers.isAgainstSolidFace(reader, newEntity.newLocation, volume, _standingDirection));
		
		// Find the updated location and verify that it is on the correct surface.
		EntityLocation newLocation = newEntity.newLocation.getRelative(_moveX, _moveY, _moveZ);
		Assert.assertTrue(SpatialHelpers.isAgainstSolidFace(reader, newLocation, volume, _standingDirection));
		
		// Write-back the result.
		newEntity.newLocation = newLocation;
		newEntity.newVelocity = new EntityLocation(0.0f, 0.0f, 0.0f);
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
		return String.format("EntityActionCrawlOnSurface(%s): %.2f %.2f %.2f", _standingDirection, _moveX, _moveY, _moveZ);
	}
}
