package com.jeffdisher.october.creatures;

import java.util.List;

import com.jeffdisher.october.actions.EntityActionCrawlOnSurface;
import com.jeffdisher.october.logic.EntityCollection;
import com.jeffdisher.october.logic.EntityMovementHelpers;
import com.jeffdisher.october.logic.SpatialHelpers;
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
 * Handles the relatively common case of a crawling creature walking on the ground.  It just checks if they have reached
 * the target location before determining the next plan, or clearing the plan if a movement unexpectedly failed.
 */
public class PlanCrawlOnGround implements CreatureEntity.IMovementPlan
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
	// The horizontal wall we expect to be touching when we reach our destination.
	private final FacingDirection _endWallFace;

	public PlanCrawlOnGround(List<PathLocation> path
		, int targetEntityId
		, EntityLocation targetPreviousLocation
		, EntityLocation targetDestination
		, FacingDirection endWallFace
	)
	{
		// The path cannot be empty.
		Assert.assertTrue((null == path) || !path.isEmpty());
		
		_remainingPlan = path;
		_targetEntityId = targetEntityId;
		_targetPreviousLocation = targetPreviousLocation;
		_targetDestination = targetDestination;
		_endWallFace = endWallFace;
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
		EntityLocation baseLocation = mutable.newLocation;
		EntityType type = mutable.newType;
		EntityVolume volume = type.volume();
		
		// Check if movement is valid.
		EntityActionCrawlOnSurface action = null;
		ViscosityReader reader = CrawlingPlanHelpers.readerIfMovementPossible(context.previousBlockLookUp, baseLocation, volume);
		if (null != reader)
		{
			// We can move here, so apply our move.
			if (SpatialHelpers.isStandingOnGround(reader, baseLocation, volume))
			{
				// We can move normally so just find out how far we can move in one tick.
				EntityLocation oneMovement = _singleMoveDelta(baseLocation, _targetDestination, type, context.millisPerTick);
				if (!_isMoveColliding(reader, baseLocation, oneMovement, volume))
				{
					// We didn't hit anything so proceed.
					action = new EntityActionCrawlOnSurface(oneMovement.x(), oneMovement.y(), oneMovement.z(), FacingDirection.DOWN, mutable.newYaw, mutable.newPitch);
				}
				else
				{
					// There is something in the way so invalidate.
					mutable.movementPlan = null;
				}
			}
			else
			{
				// This means that the block below us broken since planning so invalidate.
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
			mutable.movementPlan = (null != _remainingPlan)
				? CrawlingPlanHelpers.buildPlan(mutable.newLocation, mutable.newType.volume().width(), _remainingPlan, _endWallFace, _targetEntityId, _targetPreviousLocation)
				: null
			;
		}
	}

	@Override
	public String toString()
	{
		int size = (null != _remainingPlan) ? _remainingPlan.size() : 0;
		return String.format("PlanCrawlOnGround(%s facing %s): followed by %d", _targetDestination, _endWallFace, size);
	}


	private static EntityLocation _singleMoveDelta(EntityLocation start, EntityLocation end, EntityType type, long millisInTick)
	{
		float seconds = (float)millisInTick / 1000.0f;
		float maximumDistance = type.blocksPerSecond() * seconds;
		EntityLocation delta = new EntityLocation(end.x() - start.x()
			, end.y() - start.y()
			, end.z() - start.z()
		);
		float scale = delta.getMagnitude();
		
		EntityLocation oneMovement;
		if (scale > maximumDistance)
		{
			oneMovement = delta.makeScaledInstance(maximumDistance / scale);
		}
		else
		{
			oneMovement = delta;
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
