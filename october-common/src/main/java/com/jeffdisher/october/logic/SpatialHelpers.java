package com.jeffdisher.october.logic;

import com.jeffdisher.october.types.AbsoluteLocation;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.EntityVolume;
import com.jeffdisher.october.types.FacingDirection;
import com.jeffdisher.october.types.FixedRegion;
import com.jeffdisher.october.types.IMutableMinimalEntity;
import com.jeffdisher.october.utils.Assert;


/**
 * A collection of static helper methods to help us make sense of the environment in higher-level ways.
 * To be clear regarding our interpretation of the XYZ coordinates:
 * -x is West-East, such that -x is West, +x is East
 * -y is South-North, such that -y is South, +y is North
 * -z is down-up, such that -z is down, +z is up
 * -the XYZ location where an entity "is" is the air block where their feet exist.
 * This means that the .0 location of any single block is considered to be the bottom, South-West corner.  The entity
 * volume then extends in the East-North-Up direction from that corner.
 */
public class SpatialHelpers
{
	/**
	 * A common helper exposed to other changes since some changes need a "move" aspect, and this allows common logic.
	 * 
	 * @param reader Used to check viscosity of blocks in the world.
	 * @param targetLocation The target location of the entity.
	 * @param volume The volume of the entity.
	 * @return True if the entity can fit in the block space rooted in targetLocation.
	 */
	public static boolean canExistInLocation(ViscosityReader reader, EntityLocation targetLocation, EntityVolume volume)
	{
		boolean isSolid = reader.isSolidBlockInVolume(targetLocation, volume, false);
		return !isSolid;
	}

	/**
	 * Returns true if the given location is standing directly solid blocks somewhere within its volume or is stuck in a
	 * block (since stuck in a block can't move, they are "unable to move down").
	 * 
	 * @param reader Used to check viscosity of blocks in the world.
	 * @param location The location where the entity is.
	 * @param volume The volume of the entity.
	 * @return True if the entity is standing directly on at least one solid block.
	 */
	public static boolean isStandingOnGround(ViscosityReader reader, EntityLocation location, EntityVolume volume)
	{
		EntityLocation vector = new EntityLocation(0.0f, 0.0f, -EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR);
		return _isStationaryWhenMoved(reader, location, volume, vector);
	}

	/**
	 * The location of the entity's feet (the centre of their model, at the very bottom).
	 * 
	 * @param entity The entity.
	 * @return The location where their feet are.
	 */
	public static EntityLocation getCentreFeetLocation(IMutableMinimalEntity entity)
	{
		return _getCentreFeetLocation(entity);
	}

	/**
	 * Finds the location of the entity's eyes.  This is the centre of their model, near the top.
	 * 
	 * @param entity The entity.
	 * @return The location where their eyes are.
	 */
	public static EntityLocation getEntityEye(IMutableMinimalEntity entity)
	{
		EntityLocation entityLocation = entity.getLocation();
		EntityVolume volume = entity.getType().volume();
		return _getEyeLocation(entityLocation, volume);
	}

	/**
	 * Finds the location of the entity's eyes.  This is the centre of their model, near the top.
	 * 
	 * @param entityLocation The base location of the entity.
	 * @param volume The total volume of the entity.
	 * @return The location where their eyes are.
	 */
	public static EntityLocation getEyeLocation(EntityLocation entityLocation, EntityVolume volume)
	{
		return _getEyeLocation(entityLocation, volume);
	}

	/**
	 * Finds the distance from a start location to the nearest edge of the given fixed region.
	 * 
	 * @param start The start location from which to measure.
	 * @param region The fixed region we are targeting.
	 * @return The diagonal distance from the eye to the nearest edge of fixed region.
	 */
	public static float distanceFromLocationToRegion(EntityLocation start, FixedRegion region)
	{
		return _distanceToTarget(start, region);
	}

	/**
	 * Finds the distance from a start location to the nearest edge of the given block.
	 * 
	 * @param start The start location from which to measure.
	 * @param block The block we are targeting.
	 * @return The diagonal distance from the eye to the nearest edge of the given block.
	 */
	public static float distanceFromLocationToBlockSurface(EntityLocation start, AbsoluteLocation block)
	{
		return _distanceToTarget(start, FixedRegion.forBlock(block));
	}

	/**
	 * Finds the distance from a start location to the nearest of a target base and volume .
	 * 
	 * @param start The start location from which to measure.
	 * @param targetBase The base of the target region.
	 * @param targetVolume The volume of the target region.
	 * @return The diagonal distance from the start to the nearest edge of the described region.
	 */
	public static float distanceFromLocationToVolume(EntityLocation start, EntityLocation targetBase, EntityVolume targetVolume)
	{
		return _distanceToTarget(start, FixedRegion.fromBaseAndVolume(targetBase, targetVolume));
	}

	/**
	 * Returns the positive fractional component of a floating-point number (for X.YY, returns 0.YY).  Note that this
	 * will always return a positive value so something like -6.7 will return 0.3.
	 * This is used to determine how far from the base of a block a location is (hence the odd negative number
	 * behaviour).
	 * 
	 * @param f The float to examine.
	 * @return The positive fractional component (difference above floor).
	 */
	public static float getPositiveFractionalComponent(float f)
	{
		return f - (float)Math.floor(f);
	}

	/**
	 * Converts an entity's yaw and pitch into an actual facing vector, sized as a unit vector (magnitude 1.0).
	 * 
	 * @param yaw The yaw ([-128..127] - 0 points North, positive values turn to the left).
	 * @param pitch The pitch ([-64..64] - 0 is "level", -64 is "straight down", and 64 is "straight up").
	 * @return The unit-magnitude facing vector.
	 */
	public static EntityLocation getUnitFacingVector(byte yaw, byte pitch)
	{
		// We will assume that we are looking at (0, 1, 0) when at 0 yaw and 0 pitch.
		
		// Radians for each kind of rotation.
		float fullCircle = 2.0f * (float)Math.PI;
		float halfCircle = (float)Math.PI;
		
		// Note that yawRadians is counter-clockwise around the positive Z (yaw - positive value turns to the left).
		float yawRadians = fullCircle * (float)yaw / 256.0f;
		
		// Note that pitchRadians is counter-clockwise around the positive X (pitch - positive value looks up).
		float pitchRadians = halfCircle * (float)pitch / 128.0f;
		
		float lookX = -(float)Math.sin(yawRadians);
		float lookY = (float)Math.cos(yawRadians);
		float lookZ = (float)Math.sin(pitchRadians);
		float distanceZ = (float)Math.cos(pitchRadians);
		
		EntityLocation raw = new EntityLocation(lookX * distanceZ, lookY * distanceZ, lookZ);
		float magnitude = raw.getMagnitude();
		return raw.makeScaledInstance(1.0f / magnitude);
	}

	/**
	 * Finds the initial ballistic vector to great to fire a projectile from source to target, subject to no air drag
	 * and a constant force of gravity, at the given initial vectorMagnitude.
	 * 
	 * @param source The starting-point of the projectile.
	 * @param target The target of the projectile.
	 * @param vectorMagnitude The initial vector magnitude to apply.
	 * @return The initial vector of the given vectorMagnitude, or null if there is no possible trajectory.
	 */
	public static EntityLocation getBallisticVector(EntityLocation source, EntityLocation target, float vectorMagnitude)
	{
		// We will assume no air drag and apply gravity linearly.
		float deltaX = target.x() - source.x();
		float deltaY = target.y() - source.y();
		float horizontalDistance = (float) Math.sqrt(deltaX * deltaX + deltaY * deltaY);
		float verticalDistance = target.z() - source.z();
		float squareMagnitude = vectorMagnitude * vectorMagnitude;
		
		// Note that this calculation of the vertical angle is the formulation shown on Wikipedia for projectile motion.
		// In this, gravity appears to be assumed to be a positive value.
		float gravity = -EntityMovementHelpers.GRAVITY_CHANGE_PER_SECOND;
		float positiveSquareRoot = (float) Math.sqrt(squareMagnitude * squareMagnitude - gravity * (gravity * horizontalDistance * horizontalDistance + 2.0f * verticalDistance * squareMagnitude));
		// Note that there are 2 solutions to this (+/- in front of positiveSquareRoot) but we use negative since it provides the most direct vector.
		float angleUp = (float) Math.atan((squareMagnitude - positiveSquareRoot) / (gravity * horizontalDistance));
		
		EntityLocation result;
		if (Float.isNaN(angleUp))
		{
			// We will return null if this isn't a possible angle.
			result = null;
		}
		else
		{
			// We need to break this 2D representation of the distance back into the 3D space.
			float verticalVector = (float) Math.sin(angleUp) * vectorMagnitude;
			float horizontalVector = (float) Math.cos(angleUp) * vectorMagnitude;
			float hozitonalScale = horizontalVector / horizontalDistance;
			float xVector = deltaX * hozitonalScale;
			float yVector = deltaY * hozitonalScale;
			
			result = new EntityLocation(xVector, yVector, verticalVector);
		}
		return result;
	}

	/**
	 * Returns true if a volume based in the given location is blocked from moving in faceDirection by a solid object.
	 * Note that this will also return true if the volume is stuck _inside_ a block.
	 * 
	 * @param reader Used to check viscosity of blocks in the world.
	 * @param location The location where the entity is based.
	 * @param volume The volume of the entity.
	 * @param faceDirection The direction to check for a solid barrier.
	 * @return True if the entity is blocked in faceDirection by a solid block.
	 */
	public static boolean isAgainstSolidFace(ViscosityReader reader, EntityLocation location, EntityVolume volume, FacingDirection faceDirection)
	{
		EntityLocation vector;
		switch (faceDirection)
		{
		case WEST:
			vector = new EntityLocation(-EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR, 0.0f, 0.0f);
			break;
		case EAST:
			vector = new EntityLocation(EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR, 0.0f, 0.0f);
			break;
		case SOUTH:
			vector = new EntityLocation(0.0f, -EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR, 0.0f);
			break;
		case NORTH:
			vector = new EntityLocation(0.0f, EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR, 0.0f);
			break;
		case DOWN:
			vector = new EntityLocation(0.0f, 0.0f, -EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR);
			break;
		case UP:
			vector = new EntityLocation(0.0f, 0.0f, EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR);
			break;
		default:
			// Only the main directions make sense here.
			throw Assert.unreachable();
		}
		return _isStationaryWhenMoved(reader, location, volume, vector);
	}


	private static boolean _isStationaryWhenMoved(ViscosityReader reader, EntityLocation location, EntityVolume volume, EntityLocation vector)
	{
		// We will just use the EntityMovementHelpers for this, showing what happens with a fall.
		_CollisionHelper helper = new _CollisionHelper(reader);
		EntityMovementHelpers.interactiveEntityMove(location, volume, vector, helper);
		// If we are still in the same place, we must be on the ground.
		return location.equals(helper.finalLocation);
	}

	private static EntityLocation _getCentreFeetLocation(IMutableMinimalEntity entity)
	{
		EntityLocation entityLocation = entity.getLocation();
		EntityVolume volume = entity.getType().volume();
		// (we want the block under our centre).
		float widthOffset = volume.width() / 2.0f;
		return entityLocation.getRelative(widthOffset, widthOffset, 0.0f);
	}

	private static float _distanceToTarget(EntityLocation eye, FixedRegion region)
	{
		// We interpret this as a rectangular prism axis-aligned bounding-box.
		float highX = region.eastX;
		float highY = region.northY;
		float highZ = region.upZ;
		float squareDistance = 0.0f;
		
		if (eye.x() < region.westX)
		{
			float delta = region.westX - eye.x();
			squareDistance += delta * delta;
		}
		else if (eye.x() > highX)
		{
			float delta = eye.x() - highX;
			squareDistance += delta * delta;
		}
		if (eye.y() < region.southY)
		{
			float delta = region.southY - eye.y();
			squareDistance += delta * delta;
		}
		else if (eye.y() > highY)
		{
			float delta = eye.y() - highY;
			squareDistance += delta * delta;
		}
		if (eye.z() < region.downZ)
		{
			float delta = region.downZ - eye.z();
			squareDistance += delta * delta;
		}
		else if (eye.z() > highZ)
		{
			float delta = eye.z() - highZ;
			squareDistance += delta * delta;
		}
		return (float)Math.sqrt(squareDistance);
	}

	private static EntityLocation _getEyeLocation(EntityLocation entityLocation, EntityVolume volume)
	{
		// The location is the bottom-south-west corner so we want to offset by half their width and most of their height.
		// We will say that their eyes are 90% of the way up their body from their feet.
		float entityEyeHeightMultiplier = 0.9f;
		
		float widthOffset = volume.width() / 2.0f;
		float heightOffset = volume.height() * entityEyeHeightMultiplier;
		return entityLocation.getRelative(widthOffset, widthOffset, heightOffset);
	}


	private static class _CollisionHelper implements EntityMovementHelpers.IInteractiveHelper
	{
		private final ViscosityReader _reader;
		public EntityLocation finalLocation;
		public _CollisionHelper(ViscosityReader reader)
		{
			_reader = reader;
		}
		@Override
		public boolean isSolid(EntityLocation base, EntityVolume volume, boolean fromAbove)
		{
			return _reader.isSolidBlockInVolume(base, volume, fromAbove);
		}
		@Override
		public void setLocationAndCancelVelocity(EntityLocation finalLocation, boolean cancelX, boolean cancelY, boolean cancelZ)
		{
			this.finalLocation = finalLocation;
		}
	}
}
