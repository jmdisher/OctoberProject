package com.jeffdisher.october.creatures;

import java.util.List;

import com.jeffdisher.october.actions.EntityActionCrawlOnSurface;
import com.jeffdisher.october.logic.EntityCollection;
import com.jeffdisher.october.pathing.PathLocation;
import com.jeffdisher.october.types.CreatureEntity;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.EntityType;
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
	// The full plan, starting with the location where this plan ends.
	private final List<PathLocation> _fullPlan;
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
		// We expect the full plan to start where this call ends.
		Assert.assertTrue(PathLocation.forEntityBase(targetDestination).equals(path.get(0)));
		
		_fullPlan = path;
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
		EntityLocation oneMovement = _singleMoveDelta(mutable.newLocation, _targetDestination, mutable.newType, context.millisPerTick);
		EntityActionCrawlOnSurface action = new EntityActionCrawlOnSurface(oneMovement.x(), oneMovement.y(), oneMovement.z(), FacingDirection.DOWN, mutable.newYaw, mutable.newPitch);
		
		if (!action.isMoveValid(context, mutable))
		{
			// This being invalid means that the plan is stale so clear it and fail.
			mutable.movementPlan = null;
			action = null;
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
			mutable.movementPlan = CrawlingPlanHelpers.buildPlan(mutable.newLocation, mutable.newType.volume().width(), _fullPlan, _endWallFace, _targetEntityId, _targetPreviousLocation);
		}
	}

	@Override
	public String toString()
	{
		int size = _fullPlan.size() - 1;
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
}
