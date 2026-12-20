package com.jeffdisher.october.creatures;

import java.util.List;

import com.jeffdisher.october.actions.EntityActionCrawlOnSurface;
import com.jeffdisher.october.logic.EntityCollection;
import com.jeffdisher.october.logic.EntityMovementHelpers;
import com.jeffdisher.october.logic.ViscosityReader;
import com.jeffdisher.october.pathing.PathLocation;
import com.jeffdisher.october.types.CreatureEntity;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.EntityType;
import com.jeffdisher.october.types.EntityVolume;
import com.jeffdisher.october.types.FacingDirection;
import com.jeffdisher.october.types.IEntityAction;
import com.jeffdisher.october.types.MutableCreature;
import com.jeffdisher.october.types.TickProcessingContext;
import com.jeffdisher.october.utils.Assert;


/**
 * Handles a creature crawling along a wall.  The crawling goes straight up or down, with no horizontal component.  It
 * just checks if they have reached the target location before determining the next plan, or clearing the plan if a
 * movement unexpectedly failed.
 */
public class PlanCrawlAlongWall implements CreatureEntity.IMovementPlan
{
	// The full plan, starting with the next step the creature must enter.  Can be null but never empty.
	private final List<PathLocation> _remainingPlan;
	// The ID of the entity this creature is currently targeting (or NO_TARGET_ENTITY_ID if none).
	private final int _targetEntityId;
	// The last location of the target which was used to determine the movementPlan (can be null if we have no target or
	// aren't tracking the current one).
	private final EntityLocation _targetPreviousLocation;
	// The location the plan wants to reach before switching to the next plan.
	private final EntityLocation _targetDestination;
	// The horizontal wall we are crawling along.
	private final FacingDirection _wall;

	public PlanCrawlAlongWall(List<PathLocation> path
		, int targetEntityId
		, EntityLocation targetPreviousLocation
		, EntityLocation targetDestination
		, FacingDirection wall
	)
	{
		// The path cannot be empty.
		Assert.assertTrue((null == path) || !path.isEmpty());
		
		_remainingPlan = path;
		_targetEntityId = targetEntityId;
		_targetPreviousLocation = targetPreviousLocation;
		_targetDestination = targetDestination;
		_wall = wall;
	}

	@Override
	public int targetEntityId()
	{
		return _targetEntityId;
	}

	@Override
	public IEntityAction<MutableCreature> planNextAction(TickProcessingContext context
		, MutableCreature mutable
	)
	{
		// Make sure that we aren't impacted by environment or swimming, then just move.
		// We want to test the move and, if it fails, clear our plan.
		EntityLocation baseLocation = mutable.newLocation;
		EntityType type = mutable.newType;
		EntityVolume volume = type.volume();
		
		// If we were pushed by something, we should have reset the plan.
		Assert.assertTrue(_targetDestination.x() == baseLocation.x());
		Assert.assertTrue(_targetDestination.y() == baseLocation.y());
		
		// Check if movement is valid.
		EntityActionCrawlOnSurface action = null;
		ViscosityReader reader = CrawlingPlanHelpers.readerIfMovementPossible(context.previousBlockLookUp, baseLocation, volume);
		if (null != reader)
		{
			// We can move here, so apply our move.
			float zRemaining = _targetDestination.z() - mutable.newLocation.z();
			Assert.assertTrue(0.0f != zRemaining);
			
			float zToMove = _singleAxisMove(mutable.newType, context.millisPerTick, zRemaining);
			if (!_isMoveColliding(reader, baseLocation, new EntityLocation(0.0f, 0.0f, zToMove), volume))
			{
				// We can do this.
				action = new EntityActionCrawlOnSurface(0.0f
					, 0.0f
					, zToMove
					, _wall
					, mutable.newYaw
					, mutable.newPitch
				);
			}
			else
			{
				// There is something in the way so invalidate.
				mutable.movementPlan = null;
			}
		}
		
		return action;
	}

	@Override
	public void updateMovementPlan(TickProcessingContext context
		, EntityCollection entityCollection
		, MutableCreature mutable
	)
	{
		// For crawling plans, we just check if we ended up in the target position and then we request the next plan.
		if (mutable.newLocation.equals(_targetDestination))
		{
			// We are done so request the helper to build us a new plan with whatever we have left.
			// A plan never ends with this plan type.
			Assert.assertTrue(null != _remainingPlan);
			mutable.movementPlan = CrawlingPlanHelpers.buildPlan(mutable.newLocation, mutable.newType.volume().width(), _remainingPlan, _wall, _targetEntityId, _targetPreviousLocation);
		}
	}

	@Override
	public String toString()
	{
		int size = (null != _remainingPlan) ? _remainingPlan.size() : 0;
		return String.format("PlanCrawlAlongWall(%s on %s): followed by %d", _targetDestination, _wall, size);
	}

	public List<PathLocation> test_getRemainingPlan()
	{
		return _remainingPlan;
	}


	private static float _singleAxisMove(EntityType type, long millisInTick, float distance)
	{
		float seconds = (float)millisInTick / 1000.0f;
		float maximumDistance = type.blocksPerSecond() * seconds;
		
		float oneMovement;
		if (Math.abs(distance) > maximumDistance)
		{
			oneMovement = Math.signum(distance) * maximumDistance;
		}
		else
		{
			oneMovement = distance;
		}
		return oneMovement;
	}

	private static boolean _isMoveColliding(ViscosityReader reader, EntityLocation start, EntityLocation oneMovement, EntityVolume volume)
	{
		_Helper helper = new _Helper(reader);
		EntityMovementHelpers.interactiveEntityMove(start, volume, oneMovement, helper);
		return helper.didCollide;
	}


	private static class _Helper implements EntityMovementHelpers.IInteractiveHelper
	{
		private final ViscosityReader _reader;
		public boolean didCollide;
		
		public _Helper(ViscosityReader reader)
		{
			_reader = reader;
		}
		@Override
		public void setLocationAndCancelVelocity(EntityLocation finalLocation, boolean cancelX, boolean cancelY, boolean cancelZ)
		{
			this.didCollide = cancelX || cancelY || cancelZ;
		}
		@Override
		public boolean isSolid(EntityLocation base, EntityVolume volume, boolean fromAbove)
		{
			return _reader.isSolidBlockInVolume(base, volume, fromAbove);
		}
	}
}
