package com.jeffdisher.october.creatures;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.jeffdisher.october.aspects.BlockAspect;
import com.jeffdisher.october.aspects.Environment;
import com.jeffdisher.october.logic.EntityMovementHelpers;
import com.jeffdisher.october.logic.ViscosityReader;
import com.jeffdisher.october.pathing.PathLocation;
import com.jeffdisher.october.types.CreatureEntity;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.EntityVolume;
import com.jeffdisher.october.types.FacingDirection;
import com.jeffdisher.october.types.TickProcessingContext;
import com.jeffdisher.october.utils.Assert;


/**
 * Helpers to create the appropriate crawling plan variants based on the steps to be taken by a creature.
 */
public class CrawlingPlanHelpers
{
	/**
	 * The constant for the distance from the very corner which we will consider in range for a "crawl around" case.
	 */
	public static final float CLIMB_AROUND_OFFSET = 0.1f;

	/**
	 * A helper to create a new IMovementPlan based on the creature's remaining continuingPath and other factors.
	 * 
	 * @param baseLocation The location of the creature.
	 * @param width The width of the creature.
	 * @param continuingPath The remaining path planned for the creature (cannot be null or empty).
	 * @param startingFacing The wall the creature is current "facing" (for descent cases).
	 * @param targetEntityId The ID of the creature's current target (may be 0).
	 * @param targetPreviousLocation The previous location of the target entity (may be null).
	 * @return The new movement plan (null if this is the effective end of continuingPath).
	 */
	public static CreatureEntity.IMovementPlan buildPlan(EntityLocation baseLocation
		, float width
		, List<PathLocation> continuingPath
		, FacingDirection startingFacing
		, int targetEntityId
		, EntityLocation targetPreviousLocation
	)
	{
		// We always expect the continuingPath to be the first entry here.
		Assert.assertTrue(PathLocation.forEntityBase(baseLocation).equals(continuingPath.get(0)));
		
		// If this is the last element of the path, we will consider it done.
		return (1 == continuingPath.size())
			? _handleExtraneousCrawlDownCase(baseLocation, continuingPath, startingFacing, targetEntityId, targetPreviousLocation)
			: _handleMultiStep(baseLocation, width, continuingPath, startingFacing, targetEntityId, targetPreviousLocation)
		;
	}

	/**
	 * A utility method which exists just to encapsulate a common idiom across some of the plan implementations.  It
	 * checks that there is no environmental vector acting on the creature and that it isn't under water or stuck in a
	 * block.  If everything looks ok, it returns a ViscosityReader.
	 * 
	 * @param previousBlockLookUp The block look-up helper.
	 * @param baseLocation The current base location of the creature.
	 * @param volume The volume of the creature.
	 * @return A new reader or null, if the creature shouldn't move in this tick.
	 */
	public static ViscosityReader readerIfMovementPossible(TickProcessingContext.IBlockFetcher previousBlockLookUp
		, EntityLocation baseLocation
		, EntityVolume volume
	)
	{
		Environment env = Environment.getShared();
		
		// If we are being pushed by an environmental vector, do nothing.
		ViscosityReader validReader = null;
		EntityLocation environmentalVelocity = EntityMovementHelpers.getEnvironmentalVector(env, previousBlockLookUp, baseLocation, volume);
		if (environmentalVelocity.isZero())
		{
			// We can continue.
			
			// If we are under water, do nothing (crawlers currently can't swim).
			ViscosityReader reader = new ViscosityReader(env, previousBlockLookUp);
			float currentViscosity = reader.getMaxStillViscosityInVolume(baseLocation, volume);
			if (currentViscosity < BlockAspect.VISOSITY_FLOAT_SWIMMABLE)
			{
				// We can move here, so apply our move.
				validReader = reader;
			}
			else
			{
				// We are either stuck in a block or are in water so don't move.
			}
		}
		else
		{
			// There is some environmental force applied to us so we won't move (crawlers currently can't handle this).
		}
		return validReader;
	}


	private static FacingDirection _findSecondHorizontalDirection(PathLocation basePath, PathLocation nextPath, FacingDirection firstDirection, List<PathLocation> fullPlan)
	{
		// We use this helper to find the direction of the second step, for optimally orienting horizontal movement.
		// This is only of real interest when the second step would normally involve going up or down, since we need to know what the relevant face of the block is.
		// This should only return null if the path was going straight up and ended without stepping back onto solid.
		FacingDirection secondDirection = null;
		PathLocation prevPath = nextPath;
		for (int i = 2; (i < fullPlan.size()) && (null == secondDirection); ++i)
		{
			PathLocation next = fullPlan.get(i);
			FacingDirection dir = PathLocation.adjacentDirection(prevPath, next);
			prevPath = next;
			switch (dir)
			{
			case WEST:
			case EAST:
			case SOUTH:
			case NORTH:
				// This is a flat step, so the one we will use.
				secondDirection = dir;
				break;
			case DOWN:
				// We are doing down, so we should take the reverse face of the firstDirection to slide down the wall adjacent to where we entered.
				secondDirection = _reverseHorizontal(firstDirection);
				break;
			case UP:
				// We are doing up, so we need to continue down this path until we find out where we step back onto solid (and use that direction.
				break;
			default:
				throw Assert.unreachable();
			}
		}
		return secondDirection;
	}

	private static FacingDirection _reverseHorizontal(FacingDirection start)
	{
		FacingDirection reversed;
		switch (start)
		{
		case WEST:
			reversed = FacingDirection.EAST;
			break;
		case EAST:
			reversed = FacingDirection.WEST;
			break;
		case SOUTH:
			reversed = FacingDirection.NORTH;
			break;
		case NORTH:
			reversed = FacingDirection.SOUTH;
			break;
		default:
			throw Assert.unreachable();
		}
		return reversed;
	}

	private static CreatureEntity.IMovementPlan _handleCrawlHorizontal(EntityLocation baseLocation
		, float width
		, List<PathLocation> continuingPath
		, int targetEntityId
		, EntityLocation targetPreviousLocation
		, FacingDirection firstDirection
	)
	{
		PathLocation basePath = PathLocation.forEntityBase(baseLocation);
		PathLocation nextPath = continuingPath.get(1);
		
		// If we are just moving horizontally, just determine the final step location in the next path location.
		FacingDirection eventualDirection = _findSecondHorizontalDirection(basePath, nextPath, firstDirection, continuingPath);
		if (null == eventualDirection)
		{
			eventualDirection = _reverseHorizontal(firstDirection);
		}
		EntityLocation targetLocation = CreatureMovementHelpers.findStepLocation(baseLocation, width, nextPath, eventualDirection);
		
		// We can create the plan, consuming this first element of the path.
		List<PathLocation> mutablePath = new ArrayList<>(continuingPath);
		mutablePath.remove(0);
		List<PathLocation> newPath = Collections.unmodifiableList(mutablePath);
		
		return new PlanCrawlOnGround(newPath, targetEntityId, targetPreviousLocation, targetLocation, eventualDirection);
	}

	private static CreatureEntity.IMovementPlan _handleCrawlDown(EntityLocation baseLocation
		, List<PathLocation> continuingPath
		, FacingDirection startingFacing
		, int targetEntityId
		, EntityLocation targetPreviousLocation
	)
	{
		// In the descending case, we don't really make any decisions.  Instead, just crawl all the way to the bottom, along our facing wall.
		List<PathLocation> mutablePath = new ArrayList<>(continuingPath);
		
		// We always remove the first entry since it is where we currently are.
		mutablePath.remove(0);
		
		// We know that the first step is already down (since we were called) so we can proceed from there.
		while ((mutablePath.size() > 1) && (FacingDirection.DOWN == PathLocation.adjacentDirection(mutablePath.get(0), mutablePath.get(1))))
		{
			mutablePath.remove(0);
		}
		PathLocation lowestPath = mutablePath.get(0);
		
		List<PathLocation> newPath = Collections.unmodifiableList(mutablePath);
		EntityLocation bottomLocation = lowestPath.getBaseLocation();
		EntityLocation targetDestination = new EntityLocation(baseLocation.x(), baseLocation.y(), bottomLocation.z());
		return new PlanCrawlAlongWall(newPath, targetEntityId, targetPreviousLocation, targetDestination, startingFacing);
	}

	private static CreatureEntity.IMovementPlan _handleCrawlUp(EntityLocation baseLocation
		, float width
		, List<PathLocation> continuingPath
		, int targetEntityId
		, EntityLocation targetPreviousLocation
	)
	{
		// Ascending the wall is a bit more complicated since have the special-case of needing to "crawl around" the top block so we don't hang in the air.
		// Since we always end a path on solid ground, we know that there is a "crawl around" case in the continuingPath.
		// Note, also, that we might be checking this because we reached the highest point in the ascent or because we are on the ground, so check those cases.
		// This "on the ground" case also has 2 variants:  (1) we are positioned against the correct wall and (2) this path is new so we aren't positioned against the wall, yet.
		
		PathLocation basePath = PathLocation.forEntityBase(baseLocation);
		PathLocation nextPath = continuingPath.get(1);
		
		// We will first check to see if we are against the expected wall, to determine if we are just starting a path here and need to position.
		FacingDirection finalDirection = _findSecondHorizontalDirection(basePath, nextPath, FacingDirection.UP, continuingPath);
		EntityLocation finalLocation = CreatureMovementHelpers.findStepLocation(baseLocation, width, basePath, finalDirection);
		
		// We need to check that the X and Y are correctly aligned, but the Z is a different concern.
		boolean isInPosition = (baseLocation.x() == finalLocation.x()) && (baseLocation.y() == finalLocation.y());
		
		CreatureEntity.IMovementPlan newPlan;
		if (isInPosition)
		{
			// We are correctly positioned to climb so find the top and the location where we can apply the "crawl around".
			// NOTE:  We always end on solid ground so we know that the last element cannot be pointing UP.
			// NOTE:  We don't check the 0 since it is the lagging one, meaning the point below the highest point:  Where we will end up.
			List<PathLocation> mutablePath = new ArrayList<>(continuingPath);
			while (FacingDirection.UP == PathLocation.adjacentDirection(mutablePath.get(1), mutablePath.get(2)))
			{
				mutablePath.remove(0);
			}
			PathLocation highestPath = mutablePath.get(1);
			
			EntityLocation highestLocation = highestPath.getBaseLocation();
			
			// Since we know that we will need to "crawl around", make sure that we back-off the Z by the right amount.
			float highZ = highestLocation.z();
			float expectedZ = highZ - CLIMB_AROUND_OFFSET;
			EntityLocation climbDestination = new EntityLocation(baseLocation.x(), baseLocation.y(), expectedZ);
			
			// Now, if we are already in this location, we need to "crawl around".
			if (baseLocation.equals(climbDestination))
			{
				// Crawl around.
				float xClimb = baseLocation.x();
				float yClimb = baseLocation.y();
				boolean shouldSkipDiagonal;
				switch (finalDirection)
				{
				case WEST:
					xClimb -= CLIMB_AROUND_OFFSET;
					shouldSkipDiagonal = true;
					break;
				case EAST:
					xClimb += CLIMB_AROUND_OFFSET;
					shouldSkipDiagonal = false;
					break;
				case SOUTH:
					yClimb -= CLIMB_AROUND_OFFSET;
					shouldSkipDiagonal = true;
					break;
				case NORTH:
					yClimb += CLIMB_AROUND_OFFSET;
					shouldSkipDiagonal = false;
					break;
				default:
					// This is invalid.
					throw Assert.unreachable();
				}
				
				// We need to remove 1 or 2 elements from the path, depending on if this is positive or negative direction (since negative direction skips the diagonal).
				mutablePath.remove(0);
				if (shouldSkipDiagonal)
				{
					mutablePath.remove(0);
				}
				
				List<PathLocation> newPath = Collections.unmodifiableList(mutablePath);
				EntityLocation firstStep = new EntityLocation(baseLocation.x(), baseLocation.y(), highZ);
				EntityLocation aroundStepTarget = new EntityLocation(xClimb, yClimb, highZ);
				newPlan = new PlanCrawlAroundCorner(newPath, targetEntityId, targetPreviousLocation, firstStep, finalDirection, aroundStepTarget, FacingDirection.DOWN);
			}
			else
			{
				// Climb up.
				List<PathLocation> newPath = Collections.unmodifiableList(mutablePath);
				newPlan = new PlanCrawlAlongWall(newPath, targetEntityId, targetPreviousLocation, climbDestination, finalDirection);
			}
		}
		else
		{
			// Just move us into this position as a degenerate horizontal case (don't remove any path steps).
			newPlan = new PlanCrawlOnGround(continuingPath, targetEntityId, targetPreviousLocation, finalLocation, finalDirection);
		}
		return newPlan;
	}

	private static CreatureEntity.IMovementPlan _handleMultiStep(EntityLocation baseLocation
		, float width
		, List<PathLocation> continuingPath
		, FacingDirection startingFacing
		, int targetEntityId
		, EntityLocation targetPreviousLocation
	)
	{
		PathLocation basePath = PathLocation.forEntityBase(baseLocation);
		PathLocation nextPath = continuingPath.get(1);
		FacingDirection firstDirection = PathLocation.adjacentDirection(basePath, nextPath);
		CreatureEntity.IMovementPlan newPlan;
		switch (firstDirection)
		{
		case WEST:
		case EAST:
		case SOUTH:
		case NORTH:
			// Note that we need to handle the case where we haven't properly finished descending a wall.
			if (baseLocation.z() > basePath.getBaseLocation().z())
			{
				// We need to descend before we can continue.
				newPlan = _handleExtraneousCrawlDownCase(baseLocation, continuingPath, startingFacing, targetEntityId, targetPreviousLocation);
			}
			else
			{
				// Standard crawling on ground case.
				newPlan = _handleCrawlHorizontal(baseLocation, width, continuingPath, targetEntityId, targetPreviousLocation, firstDirection);
			}
			break;
		case DOWN:
			newPlan = _handleCrawlDown(baseLocation, continuingPath, startingFacing, targetEntityId, targetPreviousLocation);
			break;
		case UP:
			newPlan = _handleCrawlUp(baseLocation, width, continuingPath, targetEntityId, targetPreviousLocation);
			break;
		default:
			// This is invalid.
			throw Assert.unreachable();
		}
		return newPlan;
	}

	private static CreatureEntity.IMovementPlan _handleExtraneousCrawlDownCase(EntityLocation baseLocation
		, List<PathLocation> continuingPath
		, FacingDirection startingFacing
		, int targetEntityId
		, EntityLocation targetPreviousLocation
	)
	{
		PathLocation basePath = PathLocation.forEntityBase(baseLocation);
		EntityLocation bottomLocation = basePath.getBaseLocation();
		
		PlanCrawlAlongWall descent;
		if (baseLocation.z() > bottomLocation.z())
		{
			// We can still descend so create the plan without touching the path.
			EntityLocation targetDestination = new EntityLocation(baseLocation.x(), baseLocation.y(), bottomLocation.z());
			descent = new PlanCrawlAlongWall(continuingPath, targetEntityId, targetPreviousLocation, targetDestination, startingFacing);
		}
		else
		{
			// We are settled so this must be a case where we are actually just done.
			descent = null;
		}
		return descent;
	}
}
