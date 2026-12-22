package com.jeffdisher.october.creatures;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import com.jeffdisher.october.actions.EntityActionSimpleMove;
import com.jeffdisher.october.aspects.BlockAspect;
import com.jeffdisher.october.aspects.Environment;
import com.jeffdisher.october.logic.EntityMovementHelpers;
import com.jeffdisher.october.logic.ViscosityReader;
import com.jeffdisher.october.logic.SpatialHelpers;
import com.jeffdisher.october.pathing.PathFinder;
import com.jeffdisher.october.pathing.PathLocation;
import com.jeffdisher.october.pathing.WalkingNavigator;
import com.jeffdisher.october.subactions.EntitySubActionJump;
import com.jeffdisher.october.subactions.EntitySubActionStepUp;
import com.jeffdisher.october.subactions.EntitySubActionSwim;
import com.jeffdisher.october.types.CreatureEntity;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.EntityType;
import com.jeffdisher.october.types.EntityVolume;
import com.jeffdisher.october.types.FacingDirection;
import com.jeffdisher.october.types.FixedRegion;
import com.jeffdisher.october.types.IEntitySubAction;
import com.jeffdisher.october.types.MinimalEntity;
import com.jeffdisher.october.types.MutableCreature;
import com.jeffdisher.october.types.TickProcessingContext;
import com.jeffdisher.october.utils.Assert;


/**
 * Helpers related to AI logic around around how creatures move through the world.
 */
public class CreatureMovementHelpers
{
	/**
	 * How far a creature will look for a target location when performing a random idle movement.
	 */
	public static final float RANDOM_MOVEMENT_DISTANCE = 3.5f;
	/**
	 * The minimum number of millis we can wait from our last action until we decide to make a deliberate plan.
	 */
	public static final long MINIMUM_MILLIS_TO_ACTION = 1_000L;
	/**
	 * The chance of making an idle action instead, of we fail to make a deliberate action when acting.
	 */
	public static final int IDLE_ACTION_DENOMINATOR = 30;


	/**
	 * Finds an EntityLocation on the same z-level as the current creatureLocation which is somewhere along the path
	 * described by fullPath.  The returned location will be as far along the fullPath as the creature could walk
	 * without needing to walk around a hole or barrier.
	 * 
	 * @param supplier Looks up the viscosity of various blocks.
	 * @param creatureLocation The creature's location.
	 * @param creatureType The type of creature.
	 * @param fullPath The full planned path (cannot be null but can be empty).
	 * @return A direct target location along the fullPath, null if the fullPath is empty, none of the path is on the
	 * creatureLocation's z-level, or none of the blocks on the z-level are on solid blocks, a non-colliding location
	 * was not found.
	 */
	public static EntityLocation findDirectTarget(ViscosityReader supplier
		, EntityLocation creatureLocation
		, EntityType creatureType
		, List<PathLocation> fullPath
	)
	{
		// We just want to find the furthest-away block on the same z-level.
		PathLocation startBlock = PathLocation.forEntityBase(creatureLocation);
		PathLocation prev = startBlock;
		PathLocation furthestBlock = null;
		boolean canSelect = false;
		for (PathLocation next : fullPath)
		{
			FacingDirection direction = PathLocation.adjacentDirection(prev, next);
			if ((FacingDirection.DOWN == direction) || (FacingDirection.UP == direction))
			{
				break;
			}
			else
			{
				// Check that the block under this is solid.
				if (supplier.isSolidBlockInVolume(next.getRelative(0, 0, -1).getBaseLocation(), new EntityVolume(0.01f, 0.01f), true))
				{
					// We want to avoid the first block, since that would mean discarding the entire plan for potentially only half a step.
					if (canSelect)
					{
						furthestBlock = next;
					}
					else
					{
						canSelect = true;
					}
				}
				else
				{
					break;
				}
			}
			prev = next;
		}
		
		EntityLocation directTarget;
		if (null != furthestBlock)
		{
			// For now, just keep us where we are in the block and walk to the new block.
			EntityVolume volume = creatureType.volume();
			// (we recreate the start so we can determine the distance as a whole number)
			EntityLocation entityStart = startBlock.getBaseLocation();
			EntityLocation entityEnd = furthestBlock.getBaseLocation();
			float distanceX = entityEnd.x() - entityStart.x();
			float distanceY = entityEnd.y() - entityStart.y();
			EntityLocation totalDistanceToMove = new EntityLocation(distanceX, distanceY, 0.0f);
			
			// NOTE:  We only ever want direct paths to be walking directly on a surface (the creature might currently be mid-air).
			EntityLocation groundCreatureLocation = new EntityLocation(creatureLocation.x()
				, creatureLocation.y()
				, entityStart.z()
			);
			
			// Run the move (helper.result is null if colliding).
			_NoCollideHelper helper = new _NoCollideHelper(supplier);
			EntityMovementHelpers.interactiveEntityMove(groundCreatureLocation, volume, totalDistanceToMove, helper);
			directTarget = helper.result;
			
			// Given that we started and ended on a flat Z-level, this target must also have that level.
			Assert.assertTrue((null == directTarget) || (entityStart.z() == directTarget.z()));
		}
		else
		{
			// No target.
			directTarget = null;
		}
		return directTarget;
	}

	/**
	 * Creates an action to move a creature from creatureBaseLocation to targetBase as a direct, typically diagonal,
	 * move.
	 * 
	 * @param previousBlockLookUp Looks up previous tick's block types.
	 * @param creatureBaseLocation The creature's location.
	 * @param creatureType The type of creature.
	 * @param targetBase The target location.
	 * @param millisPerTick The number of milliseconds per tick.
	 * @param intensity The movement intensity.
	 * @return The next move toward targetBase (null if the creature is already there, would hit an obstacle or fall).
	 */
	public static EntityActionSimpleMove<MutableCreature> moveAlongDiagonalPath(TickProcessingContext.IBlockFetcher previousBlockLookUp
		, EntityLocation creatureBaseLocation
		, EntityType creatureType
		, EntityLocation targetBase
		, long millisPerTick
		, EntityActionSimpleMove.Intensity intensity
	)
	{
		// TODO:  Plumb in the starting velocity once it can be something interesting in this case (always 0, for now).
		EntityLocation creatureVelocity = EntityLocation.zero();
		// In this case, we always want to stay on the ground if we are already there.
		boolean groundConsistent = true;
		return _moveAlongDiagonalPath(previousBlockLookUp
			, creatureBaseLocation
			, creatureVelocity
			, creatureType
			, targetBase
			, millisPerTick
			, intensity
			, null
			, groundConsistent
		);
	}

	/**
	 * Finds a random movement path from creatureLocation and returns it.
	 * 
	 * @param context The tick context for random selection.
	 * @param navigator The navigator to use to interpret valid locations.
	 * @param creatureLocation The starting-point of the creature.
	 * @return The list of PathLocation objects, starting at creatureLocation, or null if there were no valid paths.
	 */
	public static List<PathLocation> findPathToRandomSpot(TickProcessingContext context
		, PathFinder.INavigator<?> navigator
		, EntityLocation creatureLocation
	)
	{
		Map<PathLocation, PathLocation> possiblePaths = PathFinder.findPlacesWithinLimit(navigator
			, creatureLocation
		);
		// We will only choose paths which don't end in air above air (jumping into the air for no reason) or in water (since none of our creatures can breathe under water).
		PathLocation currentPath = PathLocation.forEntityBase(creatureLocation);
		List<PathLocation> goodTargets1 = new ArrayList<>();
		for (Map.Entry<PathLocation, PathLocation> elt : possiblePaths.entrySet())
		{
			PathLocation end = elt.getKey();
			float endViscosity = navigator.getViscosityAtBase(end.getBaseLocation());
			boolean shouldInclude = true;
			if (endViscosity >= BlockAspect.VISOSITY_FLOAT_SWIMMABLE)
			{
				// This path ends in water so don't include it.
				shouldInclude = false;
			}
			else if (currentPath.equals(end))
			{
				// We don't want to end where we started.
				shouldInclude = false;
			}
			else
			{
				PathLocation under = end.getRelative(0, 0, -1);
				float underViscosity = navigator.getViscosityAtBase(under.getBaseLocation());
				if (underViscosity < BlockAspect.VISOSITY_FLOAT_SWIMMABLE)
				{
					// This block is over top of a walkable block (meaning it was a jump) so ignore it.
					shouldInclude = false;
				}
			}
			if (shouldInclude)
			{
				goodTargets1.add(end);
			}
		}
		
		// Strip out any of the ending positions which we don't want.
		List<PathLocation> goodTargets = goodTargets1;
		
		// Just pick one of these destinations at random, or default to standing still.
		int size = goodTargets.size();
		List<PathLocation> plannedPath;
		if (size > 0)
		{
			int selection = context.randomInt.applyAsInt(size);
			// Skip over this many options (we can't really index into this and choosing the "first" would give a hash-order preference).
			PathLocation target = goodTargets.get(selection);
			
			// We can now build the plan - note that we build this in reverse since the map is back-pointers.
			plannedPath = new ArrayList<>();
			while (null != target)
			{
				plannedPath.add(0, target);
				target = possiblePaths.get(target);
			}
			// We should never see a path ending where we started.
			Assert.assertTrue(plannedPath.size() > 0);
		}
		else
		{
			plannedPath = null;
		}
		return plannedPath;
	}

	public static void validateNextStepValid(TickProcessingContext context
		, MutableCreature mutable
		, List<PathLocation> fullPlan
	)
	{
		// Invalidate:  Verify that we are in range of the next step and it isn't solid.
		PathLocation thisStep = fullPlan.get(0);
		PathLocation pathBase = PathLocation.forEntityBase(mutable.newLocation);
		
		// We might not yet have noticed that we have moved into the next step so skip this check in that case.
		if (!pathBase.equals(thisStep))
		{
			int distanceToNext = PathLocation.pathStepDistance(pathBase, thisStep);
			boolean isAdjacent = (1 == distanceToNext);
			if (isAdjacent)
			{
				// Just make sure we can move into this next step.
				ViscosityReader reader = new ViscosityReader(Environment.getShared(), context.previousBlockLookUp);
				float nextViscosity = reader.getMaxStillViscosityInVolume(thisStep.getBaseLocation(), mutable.newType.volume());
				if (BlockAspect.VISOSITY_FLOAT_SOLID == nextViscosity)
				{
					// Something is blocked so clear the plan.
					mutable.movementPlan = null;
				}
				else
				{
					// Common case:  The path is still valid so just fall through and continue.
				}
			}
			else
			{
				// We must have fallen or been pushed so clear the plan.
				mutable.movementPlan = null;
			}
		}
	}

	/**
	 * A helper for the common case of updating a walking-based movement plan with a target.  The implementation will
	 * write the new movementPlan to the given mutable, clearing it to null if the plan can't be updated.
	 * 
	 * @param context The tick context.
	 * @param mutable The creature to modify.
	 * @param targetEntityId The ID of the target entity (cannot be 0).
	 * @param targetPreviousLocation The previous location of this entity (to check if it moved).
	 */
	public static void updateTargetEntityWalkingPlan(TickProcessingContext context
		, MutableCreature mutable
		, int targetEntityId
		, EntityLocation targetPreviousLocation
	)
	{
		// The ID must be valid.
		Assert.assertTrue(CreatureEntity.NO_TARGET_ENTITY_ID != targetEntityId);
		// There must be a previous location.
		Assert.assertTrue(null != targetPreviousLocation);
		
		MinimalEntity targetEntity = context.previousEntityLookUp.getById(targetEntityId);
		
		// We expect that the validity of the target was already checked so this can't be null.
		Assert.assertTrue(null != targetEntity);
		
		if (!targetEntity.location().equals(targetPreviousLocation))
		{
			EntityType type = mutable.getType();
			EntityLocation currentLocation = mutable.getLocation();
			
			// This has moved so update the plan in response.
			EntityLocation targetLocation = targetEntity.location();
			// This has moved so update the plan in response.
			WalkingNavigator navigator = new WalkingNavigator(context.previousBlockLookUp
				, type.volume()
				, type.getPathDistance()
				, true
				, true
				, true
				, true
			);
			List<PathLocation> path = PathFinder.findPathWithLimit(navigator, currentLocation, targetLocation);
			if (null != path)
			{
				// We want to strip away the first step, since it is the current location.
				path.remove(0);
				
				// We need to store a movement plan whether this path is reduced to nothing, or not.
				CreatureEntity.IMovementPlan plan;
				if (path.size() > 0)
				{
					ViscosityReader reader = new ViscosityReader(Environment.getShared(), context.previousBlockLookUp);
					EntityLocation directLocation = CreatureMovementHelpers.findDirectTarget(reader, currentLocation, type, path);
					
					if (null != directLocation)
					{
						plan = new DirectWithDistantTarget(directLocation, targetEntityId, targetLocation);
					}
					else
					{
						plan = new PlanWithTarget(Collections.unmodifiableList(path), targetEntityId, targetLocation);
					}
				}
				else
				{
					plan = new DirectWithTarget(targetEntityId, targetLocation);
				}
				mutable.movementPlan = plan;
			}
			else
			{
				mutable.movementPlan = null;
			}
		}
	}

	public static void updateDirectTargetPlan(TickProcessingContext context
		, MutableCreature mutable
		, int targetEntityId
	)
	{
		EntityType type = mutable.getType();
		EntityLocation currentLocation = mutable.getLocation();
		
		// We have a target so see if they are within action range.
		MinimalEntity targetEntity = context.previousEntityLookUp.getById(targetEntityId);
		
		// Note that we already checked that this target is valid in an earlier check.
		Assert.assertTrue(null != targetEntity);
		
		EntityLocation sourceEyeLocation = SpatialHelpers.getEyeLocation(currentLocation, type.volume());
		FixedRegion region = FixedRegion.fromMinimal(targetEntity);
		float distance = SpatialHelpers.distanceFromLocationToRegion(sourceEyeLocation, region);
		float actionDistance = type.actionDistance();
		
		if (distance < actionDistance)
		{
			// We can drop the direct location and just keep them in-range.
			mutable.movementPlan = new NearToTarget(targetEntityId, targetEntity.location());
		}
		else
		{
			// We are still approaching them so change nothing.
		}
	}

	/**
	 * Finds an appropriate target location for a creature starting at creatureLocation, of width size, wanting to end
	 * up in targetBlock location, prepared to continue in direction from there.
	 * NOTE:  If the creature is already in direction from targetBlock, it will not move, meaning it will not end up in
	 * targetBlock (as this move will be deemed redundant).
	 * 
	 * @param creatureLocation The starting location of the creature.
	 * @param width The width of the creature.
	 * @param targetBlock The block the creature needs to end up in.
	 * @param direction The direction the creature should be oriented to leave targetBlock, later (MUST be a flat
	 * direction:  WEST, EAST, SOUTH, or NORTH).
	 * @return A reasonable location for the creature to reach, in targetBlock unless already located in the requested
	 * direction from targetBlock.
	 */
	public static EntityLocation findStepLocation(EntityLocation creatureLocation
		, float width
		, PathLocation targetBlock
		, FacingDirection direction
	)
	{
		return _findStepLocation(creatureLocation, width, targetBlock, direction);
	}

	/**
	 * This determines what a move must accomplish, based on the creatureLocation, its plannedPath, and the viscosity of
	 * the environment.  This operation should be considered read-only as it only returns a high-level interpretation of
	 * these parameters to be converted into a specific move, later on.
	 * 
	 * @param previousBlockLookUp Block fetcher.
	 * @param creatureVolume The creature's volume.
	 * @param creatureLocation The creature's starting location.
	 * @param creatureVelocity The creature's starting velocity.
	 * @param plannedPath The creature's planned path (cannot be empty and cannot include current location).
	 * @return The parameters of the move which should be taken or null if time should be passed passively.
	 */
	public static MoveParameters inferNextAction(TickProcessingContext.IBlockFetcher previousBlockLookUp
		, EntityVolume creatureVolume
		, EntityLocation creatureLocation
		, EntityLocation creatureVelocity
		, List<PathLocation> plannedPath
	)
	{
		Assert.assertTrue(!plannedPath.isEmpty());
		Environment env = Environment.getShared();
		
		// Find the direction of the first step in the path (can't be where we already are).
		PathLocation currentInPath = PathLocation.forEntityBase(creatureLocation);
		PathLocation first = plannedPath.get(0);
		Assert.assertTrue(!currentInPath.equals(first));
		FacingDirection firstDirection = PathLocation.adjacentDirection(currentInPath, first);
		
		// We want to see if the creature is standing in water.
		ViscosityReader supplier = new ViscosityReader(env, previousBlockLookUp);
		float viscosityFraction = supplier.getMaxStillViscosityInVolume(creatureLocation, creatureVolume);
		boolean isBlockSwimmable = (viscosityFraction >= BlockAspect.VISOSITY_FLOAT_SWIMMABLE) && (viscosityFraction < BlockAspect.VISOSITY_FLOAT_SOLID);
		boolean isStandingOnSolid = supplier.isSolidBlockInVolume(creatureLocation.getRelative(0.0f, 0.0f, -0.1f), new EntityVolume(0.01f, creatureVolume.width()), true);
		
		// We first extract possible interpretations.
		EntityLocation targetLocation = null;
		EntityLocation fallbackLocation = null;
		boolean shouldTryJumpOrSwim = false;
		boolean canAttemptStepUp = false;
		if (FacingDirection.UP == firstDirection)
		{
			// We might be jumping, swimming, or stepping so determine which one.
			if (plannedPath.size() > 1)
			{
				PathLocation second = plannedPath.get(1);
				FacingDirection secondDirection = PathLocation.adjacentDirection(first, second);
				
				if (FacingDirection.UP == secondDirection)
				{
					// This is either a jump or a swimming up path.
					shouldTryJumpOrSwim = true;
					if (plannedPath.size() > 2)
					{
						PathLocation third = plannedPath.get(2);
						if (0 == PathLocation.adjacentStepsZ(second, third))
						{
							FacingDirection thirdDirection = PathLocation.adjacentDirection(second, third);
							EntityLocation edgeTarget = _findStepLocation(creatureLocation, creatureVolume.width(), currentInPath, thirdDirection);
							if ((creatureLocation.x() != edgeTarget.x()) || (creatureLocation.y() != edgeTarget.y()))
							{
								targetLocation = new EntityLocation(edgeTarget.x(), edgeTarget.y(), creatureLocation.z());
								shouldTryJumpOrSwim = false;
							}
						}
					}
				}
				else
				{
					// This is either stepping up or swimming around.
					// We only care about the step case (swimming would be handled a step later).
					if (isStandingOnSolid)
					{
						// The step case.
						// Note that we use secondDirection just for simplicity since one step won't get us there.
						targetLocation = _findStepLocation(creatureLocation, creatureVolume.width(), second, secondDirection);
						canAttemptStepUp = true;
					}
					else
					{
						shouldTryJumpOrSwim = true;
					}
				}
			}
			else
			{
				// We only end with "up" if we are swimming.
				// (we can't assert that this is true since the block may have changed since the plan was made).
				// TODO:  Determine if we should fail out at this point if !isBlockSwimmable.
				shouldTryJumpOrSwim = true;
			}
		}
		else if (FacingDirection.DOWN == firstDirection)
		{
			// We are falling, so figure out which side of the block to lean against.
			// We will default to the base of the location, since that will fit us with lots of space, if nothing else.
			targetLocation = currentInPath.getBaseLocation();
			if (plannedPath.size() > 1)
			{
				// After stepping down, we need to see which direction we want to face so we know which part of the block to find.
				// Note that we can be falling down multiple blocks, so just target the south-west corner, in that case.
				PathLocation second = plannedPath.get(1);
				FacingDirection secondDirection = PathLocation.adjacentDirection(first, second);
				if (FacingDirection.DOWN == secondDirection)
				{
					// This is the down special-case, so just find the south-west corner so we can fall.
					EntityLocation pathBase = second.getBaseLocation();
					targetLocation = new EntityLocation(pathBase.x(), pathBase.y(), creatureLocation.z());
				}
				else
				{
					// Horizontal movement, so use the standard helper.
					targetLocation = _findStepLocation(creatureLocation, creatureVolume.width(), currentInPath, secondDirection);
				}
			}
		}
		else
		{
			// This is normal walking so just determine where to walk to enter this next path block.
			// Note that we use firstDirection just for simplicity since one step won't get us there.
			targetLocation = _findStepLocation(creatureLocation, creatureVolume.width(), first, firstDirection);
			// In the case where we are moving horizontally, we want a fallback to centring in the starting block in case we are over-hanging it.
			fallbackLocation = _findStepLocation(creatureLocation, creatureVolume.width(), currentInPath, firstDirection);
		}
		
		// Drop the target if it is where we already are.
		if (creatureLocation.equals(targetLocation))
		{
			targetLocation = null;
		}
		
		// Now, convert those possible interpretations into a parameter object.
		MoveParameters activeMove = null;
		if (shouldTryJumpOrSwim)
		{
			if (isStandingOnSolid)
			{
				// We always start swimming with a jump off of the ground.
				activeMove = new MoveParameters(null
					, false
					, true
					, false
					, null
				);
			}
			else if (isBlockSwimmable && (creatureVelocity.z() <= 0.0f))
			{
				// If we are falling, we want to swim.
				activeMove = new MoveParameters(null
					, false
					, false
					, true
					, null
				);
			}
			else
			{
				// In this case, we are already rising off the ground so just do nothing and drift upward.
			}
		}
		else if (null != targetLocation)
		{
			// We are just walking so check the destination and see if we can try to step up.
			activeMove = new MoveParameters(targetLocation
				, canAttemptStepUp
				, false
				, false
				, fallbackLocation
			);
		}
		
		return activeMove;
	}

	/**
	 * Synthesizes the expected action to take based on the current state of the world/creature and the MoveParameters.
	 * Can return null if the action would fail due to collision, for example.
	 * 
	 * @param previousBlockLookUp Block fetcher.
	 * @param creatureType The creature's type.
	 * @param creatureLocation The creature's starting location.
	 * @param creatureVelocity The creature's starting velocity.
	 * @param yaw The creature's starting yaw.
	 * @param pitch The creature's starting pitch.
	 * @param parameters The parameters of what kind of action should be generated.
	 * @param millisPerTick The number of milliseconds in a single game tick.
	 * @param intensity The intensity of the movement, if horizontal movement is required.
	 * @return The action to take (null if this would fail).
	 */
	public static ActionToTake synthesizeAction(TickProcessingContext.IBlockFetcher previousBlockLookUp
		, EntityType creatureType
		, EntityLocation creatureLocation
		, EntityLocation creatureVelocity
		, byte yaw
		, byte pitch
		, MoveParameters parameters
		, long millisPerTick
		, EntityActionSimpleMove.Intensity intensity
	)
	{
		ActionToTake result = null;
		
		// We check the 3 possible permutations of this.
		if (null != parameters.targetLocation)
		{
			// This is the common case of needing to walk, optionally with a step up.
			result = _buildStep(previousBlockLookUp
				, creatureLocation
				, creatureVelocity
				, creatureType
				, parameters.targetLocation
				, millisPerTick
				, intensity
				, parameters.canStepUp
			);
			
			if (null == result)
			{
				// If we fail to take a step with a direct target location, see if we can make progress with a fallback location.
				// This can only fail when there is a fallback.
				Assert.assertTrue(null != parameters.fallbackLocation);
				// NOTE:  We should keep an eye on this to see if there are cases where we can get stuck in a loop here.
				result = _buildStep(previousBlockLookUp
					, creatureLocation
					, creatureVelocity
					, creatureType
					, parameters.fallbackLocation
					, millisPerTick
					, intensity
					, parameters.canStepUp
				);
			}
		}
		else if (parameters.shouldJump)
		{
			// Just try a jump with a standing action.
			IEntitySubAction<MutableCreature> subAction = new EntitySubActionJump<>();
			EntityActionSimpleMove<MutableCreature> action = new EntityActionSimpleMove<>(0.0f
				, 0.0f
				, EntityActionSimpleMove.Intensity.STANDING
				, yaw
				, pitch
				, subAction
			);
			result = new ActionToTake(action, false);
		}
		else if (parameters.shouldSwim)
		{
			// Much like jump, but swimming.
			IEntitySubAction<MutableCreature> subAction = new EntitySubActionSwim<>();
			EntityActionSimpleMove<MutableCreature> action = new EntityActionSimpleMove<>(0.0f
				, 0.0f
				, EntityActionSimpleMove.Intensity.STANDING
				, yaw
				, pitch
				, subAction
			);
			result = new ActionToTake(action, false);
		}
		else
		{
			// This is an unimplemented case.
			throw Assert.unreachable();
		}
		return result;
	}


	private static ActionToTake _buildStep(TickProcessingContext.IBlockFetcher previousBlockLookUp
		, EntityLocation creatureBaseLocation
		, EntityLocation creatureVelocity
		, EntityType creatureType
		, EntityLocation targetBase
		, long millisPerTick
		, EntityActionSimpleMove.Intensity intensity
		, boolean canStepUp
	)
	{
		Environment env = Environment.getShared();
		ViscosityReader supplier = new ViscosityReader(env, previousBlockLookUp);
		EntityVolume volume = creatureType.volume();
		float viscosityFraction = supplier.getMaxStillViscosityInVolume(creatureBaseLocation, volume);
		EntityLocation environmentalVelocity = EntityMovementHelpers.getEnvironmentalVector(env, previousBlockLookUp, creatureBaseLocation, volume);
		float walkingBlocksPerSecond = creatureType.blocksPerSecond();
		boolean isFloating = creatureType.isFloating();
		
		// Whether or not we can step up, we will start with a normal movement.
		EntityActionSimpleMove<MutableCreature> change = EntityActionSimpleMove.moveTowardTarget(creatureBaseLocation
			, creatureVelocity
			, environmentalVelocity
			, viscosityFraction
			, targetBase
			, walkingBlocksPerSecond
			, isFloating
			, intensity
			, millisPerTick
			, null
		);
		
		boolean didApplyStep = false;
		EntityMovementHelpers.HighLevelMovementResult result = _testChange(previousBlockLookUp, creatureBaseLocation, creatureVelocity, creatureType, millisPerTick, change);
		if (null != result)
		{
			if (result.horizontalCollision())
			{
				// We collided with something so if a step up would help.
				if (canStepUp)
				{
					EntitySubActionStepUp<MutableCreature> stepUp = new EntitySubActionStepUp<>(EntitySubActionStepUp.MAX_STEP_HEIGHT);
					change = EntityActionSimpleMove.moveTowardTarget(creatureBaseLocation
						, creatureVelocity
						, environmentalVelocity
						, viscosityFraction
						, targetBase
						, walkingBlocksPerSecond
						, isFloating
						, intensity
						, millisPerTick
						, stepUp
					);
					didApplyStep = true;
					
					// Test that this works.
					result = _testChange(previousBlockLookUp, creatureBaseLocation, creatureVelocity, creatureType, millisPerTick, change);
					if (null != result)
					{
						if (result.horizontalCollision())
						{
							// This means a real failure.
							result = null;
						}
					}
				}
				else
				{
					// We will fail to create this step if we collided with a wall.
					result = null;
				}
			}
		}
		
		if (null == result)
		{
			// We hit something so we want to fail out.
			change = null;
		}
		return (null != change)
			? new ActionToTake(change, didApplyStep)
			: null
		;
	}

	private static EntityLocation _findStepLocation(EntityLocation creatureLocation
		, float width
		, PathLocation targetBlock
		, FacingDirection direction
	)
	{
		// Note that we will align our X/Y location with the direction we want to exit the block on the matching axis
		// but the step base or existing location, depending on if this is turning a corner, or not.
		EntityLocation targetBase = targetBlock.getBaseLocation();
		float positiveEdgeSubtract = width - PathLocation.PATH_UNIT * (float)Math.floor(width / PathLocation.PATH_UNIT);
		float edgeX = targetBase.x() + PathLocation.PATH_UNIT - positiveEdgeSubtract - EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR;
		float edgeY = targetBase.y() + PathLocation.PATH_UNIT - positiveEdgeSubtract - EntityMovementHelpers.POSITIVE_EDGE_COLLISION_FUDGE_FACTOR;
		
		float stepX;
		float stepY;
		if (FacingDirection.EAST == direction)
		{
			// Facing East, we want to be right against the East wall and determine where in the Y axis based on the current location.
			stepX = edgeX;
			if (creatureLocation.y() > edgeY)
			{
				stepY = edgeY;
			}
			else if (creatureLocation.y() < targetBase.y())
			{
				stepY = targetBase.y();
			}
			else
			{
				stepY = creatureLocation.y();
			}
		}
		else if (FacingDirection.WEST == direction)
		{
			// Facing West, we want to be right against the West wall and determine where in the Y axis based on the current location.
			stepX = targetBase.x();
			if (creatureLocation.y() > edgeY)
			{
				stepY = edgeY;
			}
			else if (creatureLocation.y() < targetBase.y())
			{
				stepY = targetBase.y();
			}
			else
			{
				stepY = creatureLocation.y();
			}
		}
		else if (FacingDirection.NORTH == direction)
		{
			// Facing North, we want to be right against the North wall and determine where in the X axis based on the current location.
			if (creatureLocation.x() > edgeX)
			{
				stepX = edgeX;
			}
			else if (creatureLocation.x() < targetBase.x())
			{
				stepX = targetBase.x();
			}
			else
			{
				stepX = creatureLocation.x();
			}
			stepY = edgeY;
		}
		else if (FacingDirection.SOUTH == direction)
		{
			// Facing South, we want to be right against the South wall and determine where in the X axis based on the current location.
			if (creatureLocation.x() > edgeX)
			{
				stepX = edgeX;
			}
			else if (creatureLocation.x() < targetBase.x())
			{
				stepX = targetBase.x();
			}
			else
			{
				stepX = creatureLocation.x();
			}
			stepY = targetBase.y();
		}
		else
		{
			throw Assert.unreachable();
		}
		float stepZ = targetBase.z();
		EntityLocation stepLocation = new EntityLocation(stepX, stepY, stepZ);
		return stepLocation;
	}

	private static EntityActionSimpleMove<MutableCreature> _moveAlongDiagonalPath(TickProcessingContext.IBlockFetcher previousBlockLookUp
		, EntityLocation creatureBaseLocation
		, EntityLocation creatureVelocity
		, EntityType creatureType
		, EntityLocation targetBase
		, long millisPerTick
		, EntityActionSimpleMove.Intensity intensity
		, IEntitySubAction<MutableCreature> subAction
		, boolean groundConsistent
	)
	{
		EntityActionSimpleMove<MutableCreature> change;
		if (creatureBaseLocation.equals(targetBase))
		{
			// If we already reached the destination, just return null.
			change = null;
		}
		else
		{
			// We assume that our current location and target location are on the same Z-level so verify that.
			Assert.assertTrue(0 == PathLocation.adjacentStepsZ(PathLocation.forEntityBase(creatureBaseLocation), PathLocation.forEntityBase(targetBase)));
			
			Environment env = Environment.getShared();
			ViscosityReader supplier = new ViscosityReader(env, previousBlockLookUp);
			EntityVolume volume = creatureType.volume();
			float viscosityFraction = supplier.getMaxStillViscosityInVolume(creatureBaseLocation, volume);
			
			EntityLocation environmentalVelocity = EntityMovementHelpers.getEnvironmentalVector(env, previousBlockLookUp, creatureBaseLocation, volume);
			float walkingBlocksPerSecond = creatureType.blocksPerSecond();
			boolean isFloating = creatureType.isFloating();
			change = EntityActionSimpleMove.moveTowardTarget(creatureBaseLocation
				, creatureVelocity
				, environmentalVelocity
				, viscosityFraction
				, targetBase
				, walkingBlocksPerSecond
				, isFloating
				, intensity
				, millisPerTick
				, subAction
			);
			
			// Test if this action would actually apply, given what we know about the world.
			EntityMovementHelpers.HighLevelMovementResult result = _testChange(previousBlockLookUp, creatureBaseLocation, creatureVelocity, creatureType, millisPerTick, change);
			if (null != result)
			{
				if (result.horizontalCollision())
				{
					result = null;
				}
			}
			if (groundConsistent && (null != result))
			{
				// We only allow this if we end standing on the ground.
				boolean mustEndOnGround = SpatialHelpers.isStandingOnGround(supplier, creatureBaseLocation, volume);
				if (mustEndOnGround && !SpatialHelpers.isStandingOnGround(supplier, result.location(), volume))
				{
					result = null;
				}
			}
			
			if (null == result)
			{
				// We hit something so we want to fail out.
				change = null;
			}
		}
		return change;
	}

	private static EntityMovementHelpers.HighLevelMovementResult _testChange(TickProcessingContext.IBlockFetcher previousBlockLookUp
		, EntityLocation creatureBaseLocation
		, EntityLocation creatureVelocity
		, EntityType creatureType
		, long millisPerTick
		, EntityActionSimpleMove<MutableCreature> change
	)
	{
		TickProcessingContext fakeContext = new TickProcessingContext(0L
			, previousBlockLookUp
			, null
			, null
			, null
			, null
			, null
			, null
			, null
			, null
			, null
			, null
			, null
			, null
			, millisPerTick
			, 0L
		);
		MutableCreature fakeEntity = MutableCreature.existing(CreatureEntity.create(-1, creatureType, creatureBaseLocation, 0L));
		fakeEntity.newVelocity = creatureVelocity;
		EntityMovementHelpers.HighLevelMovementResult result = change.applyChangeForResult(fakeContext, fakeEntity);
		return result;
	}


	/**
	 * Input parameters describing what kind of move is expected, based on the plan used to construct it.
	 */
	public static record MoveParameters(EntityLocation targetLocation
		, boolean canStepUp
		, boolean shouldJump
		, boolean shouldSwim
		, EntityLocation fallbackLocation
	) {}

	/**
	 * The type of action synthesized to take based on MoveParameters so that the caller knows how to update its state.
	 */
	public static record ActionToTake(EntityActionSimpleMove<MutableCreature> action
		, boolean didStepUp
	) {}

	private static class _NoCollideHelper implements EntityMovementHelpers.IInteractiveHelper
	{
		private final ViscosityReader _reader;
		public EntityLocation result;
		
		public _NoCollideHelper(ViscosityReader reader)
		{
			_reader = reader;
		}
		@Override
		public void setLocationAndCancelVelocity(EntityLocation finalLocation, boolean cancelX, boolean cancelY, boolean cancelZ)
		{
			// We only store the result if there were no collisions.
			if (!cancelX && !cancelY && !cancelZ)
			{
				this.result = finalLocation;
			}
		}
		@Override
		public boolean isSolid(EntityLocation base, EntityVolume volume, boolean fromAbove)
		{
			return _reader.isSolidBlockInVolume(base, volume, fromAbove);
		}
	}
}
