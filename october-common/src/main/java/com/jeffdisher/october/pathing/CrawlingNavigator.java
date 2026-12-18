package com.jeffdisher.october.pathing;

import com.jeffdisher.october.aspects.BlockAspect;
import com.jeffdisher.october.aspects.Environment;
import com.jeffdisher.october.logic.ViscosityReader;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.EntityVolume;
import com.jeffdisher.october.types.FacingDirection;
import com.jeffdisher.october.types.TickProcessingContext;
import com.jeffdisher.october.utils.Assert;


/**
 * An implementation of the INavigator interface which provides path finding support for creatures which crawl.
 * Note that, in order to keep things simpler, we currently support a simplified subset of crawling operations which are
 * technically supported by the associated actions:
 * -creatures can crawl in any direction on the ground
 * -when climbing a wall, a crawling creature can only go straight up or down
 * -there is currently no support for climbing on the ceiling
 * 
 * The reason for this reduced set of features is to simplify the generation of actions from the plan.  It is reasonable
 * to generate plans for arbitrary surface crawling scenarios but converting all of those cases into actions is very
 * complex.  If an elegant approach is found in the future (probably by packaging more meta-data with the plan), then
 * this restriction may be lifted.
 */
public class CrawlingNavigator implements PathFinder.INavigator<CrawlingSpot>
{
	/**
	 * We only have baseline cost for crawling.
	 */
	public static final float COST = 1.0f * PathLocation.PATH_UNIT;


	private final TickProcessingContext.IBlockFetcher _previousBlockLookUp;
	private final EntityVolume _volume;
	private final float _limit;

	public CrawlingNavigator(TickProcessingContext.IBlockFetcher previousBlockLookUp
		, EntityVolume volume
		, float limit
	)
	{
		_previousBlockLookUp = previousBlockLookUp;
		_volume = volume;
		_limit = limit;
	}

	@Override
	public CrawlingSpot startSpot(EntityLocation entityBase)
	{
		// We can start here so long as it isn't stuck in a block.
		float viscosity = _findMaxViscosityFromBase(entityBase);
		boolean isAllowed = (viscosity < BlockAspect.VISOSITY_FLOAT_SOLID);
		
		CrawlingSpot result = null;
		if (isAllowed)
		{
			// We want to check all the adjacent locations to see where solid blocks are.
			PathLocation baseLocation = PathLocation.forEntityBase(entityBase);
			boolean hasWestWall = (BlockAspect.VISOSITY_FLOAT_SOLID == _findMaxViscosityFromBlock(baseLocation.getRelative(-1, 0, 0)));
			boolean hasEastWall = (BlockAspect.VISOSITY_FLOAT_SOLID == _findMaxViscosityFromBlock(baseLocation.getRelative(1, 0, 0)));
			boolean hasSouthWall = (BlockAspect.VISOSITY_FLOAT_SOLID == _findMaxViscosityFromBlock(baseLocation.getRelative(0, -1, 0)));
			boolean hasNorthWall = (BlockAspect.VISOSITY_FLOAT_SOLID == _findMaxViscosityFromBlock(baseLocation.getRelative(0, 1, 0)));
			boolean hasDownWall = (BlockAspect.VISOSITY_FLOAT_SOLID == _findMaxViscosityFromBlock(baseLocation.getRelative(0, 0, -1)));
			
			// We can only start somewhere if we are able to touch at least a single face (note that we might not actually be able to reach it, though, so this might need tuning).
			if (hasWestWall
				|| hasEastWall
				|| hasSouthWall
				|| hasNorthWall
				|| hasDownWall
			)
			{
				float distance = 0.0f;
				result = new CrawlingSpot(baseLocation
					, distance
					, null
					, hasDownWall
					, hasWestWall
					, hasEastWall
					, hasSouthWall
					, hasNorthWall
				);
			}
		}
		return result;
	}

	@Override
	public CrawlingSpot enterSpot(CrawlingSpot from, PathLocation location)
	{
		// We will only bother trying this if the current location is not solid.
		float viscosity = _findMaxViscosityFromBlock(location);
		boolean isAllowed = (viscosity < BlockAspect.VISOSITY_FLOAT_SOLID);
		
		CrawlingSpot result = null;
		if (isAllowed)
		{
			// We need to check the direction of travel in order to check if there are common walls or if we could be a hanging diagonal.
			boolean hasWestWall = (BlockAspect.VISOSITY_FLOAT_SOLID == _findMaxViscosityFromBlock(location.getRelative(-1, 0, 0)));
			boolean hasEastWall = (BlockAspect.VISOSITY_FLOAT_SOLID == _findMaxViscosityFromBlock(location.getRelative(1, 0, 0)));
			boolean hasSouthWall = (BlockAspect.VISOSITY_FLOAT_SOLID == _findMaxViscosityFromBlock(location.getRelative(0, -1, 0)));
			boolean hasNorthWall = (BlockAspect.VISOSITY_FLOAT_SOLID == _findMaxViscosityFromBlock(location.getRelative(0, 1, 0)));
			boolean hasDownWall = (BlockAspect.VISOSITY_FLOAT_SOLID == _findMaxViscosityFromBlock(location.getRelative(0, 0, -1)));
			
			// Note that we currently only allow vertical movement on walls (no horizontal shifting).
			// If we are moving vertically, we only take an intersection of the walls touched by the previous step.
			// If we are moving horizontally, we must be on the ground and have either been on the ground or climbed in the direction of a wall.
			PathLocation previousStep = from.location;
			FacingDirection direction = PathLocation.adjacentDirection(previousStep, location);
			switch(direction)
			{
			case WEST:
			case EAST:
			case SOUTH:
			case NORTH:
				if (from.isOnGround)
				{
					// If we were on the ground, we could be climbing, continuing, or stepping off a ledge.
					if (hasDownWall)
					{
						// We are just walking, so don't filter any walls.
					}
					else
					{
						// We only keep the wall we slipped from (so, opposite of direction of travel).
						hasWestWall = (FacingDirection.EAST == direction);
						hasEastWall = (FacingDirection.WEST == direction);
						hasSouthWall = (FacingDirection.NORTH == direction);
						hasNorthWall = (FacingDirection.SOUTH == direction);
					}
				}
				else
				{
					// This is only allowed if we are climbing onto a ledge.
					if (hasDownWall && (null != from.previousSpot))
					{
						CrawlingSpot lastWall = from.previousSpot;
						if (lastWall.canConsiderWestWall && (FacingDirection.WEST == direction))
						{
							// Ok.
						}
						else if (lastWall.canConsiderEastWall && (FacingDirection.EAST == direction))
						{
							// Ok.
						}
						else if (lastWall.canConsiderSouthWall && (FacingDirection.SOUTH == direction))
						{
							// Ok.
						}
						else if (lastWall.canConsiderNorthWall && (FacingDirection.NORTH == direction))
						{
							// Ok.
						}
						else
						{
							// We were climbing a different wall, so no.
							isAllowed = false;
						}
					}
					else
					{
						isAllowed = false;
					}
				}
				break;
			case DOWN:
			case UP:
				// As we climb up or down, we can't change which wall we are on so make sure that there is overlap.
				hasWestWall &= from.canConsiderWestWall;
				hasEastWall &= from.canConsiderEastWall;
				hasSouthWall &= from.canConsiderSouthWall;
				hasNorthWall &= from.canConsiderNorthWall;
				
				if (FacingDirection.UP == direction)
				{
					// We can end up with no walls if we climbed to the top of a wall and are about to crawl onto the ledge.
					isAllowed = (from.canConsiderWestWall || from.canConsiderEastWall || from.canConsiderSouthWall || from.canConsiderNorthWall);
				}
				else
				{
					// When climbing down the wall, we can't end up with no walls around us (falling).
					isAllowed = (hasWestWall || hasEastWall || hasSouthWall || hasNorthWall);
				}
				break;
			default:
				throw Assert.unreachable();
			}
			
			if (isAllowed)
			{
				float distance = from.distance + COST;
				if (distance <= _limit)
				{
					result = new CrawlingSpot(location
						, distance
						, from
						, hasDownWall
						, hasWestWall
						, hasEastWall
						, hasSouthWall
						, hasNorthWall
					);
				}
			}
		}
		return result;
	}

	@Override
	public float getViscosityAtBase(EntityLocation base)
	{
		return _findMaxViscosityFromBase(base);
	}


	private float _findMaxViscosityFromBlock(PathLocation block)
	{
		return _findMaxViscosityFromBase(block.getBaseLocation());
	}

	private float _findMaxViscosityFromBase(EntityLocation blockBase)
	{
		// We just use the common ViscosityReader and convert those results to these high-level thresholds.
		ViscosityReader reader = new ViscosityReader(Environment.getShared(), _previousBlockLookUp);
		return reader.getMaxStillViscosityInVolume(blockBase, _volume);
	}
}
