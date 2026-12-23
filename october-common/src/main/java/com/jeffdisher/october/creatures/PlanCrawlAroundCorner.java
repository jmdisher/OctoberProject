package com.jeffdisher.october.creatures;

import java.util.List;

import com.jeffdisher.october.actions.EntityActionCrawlAroundCorner;
import com.jeffdisher.october.logic.EntityCollection;
import com.jeffdisher.october.pathing.PathLocation;
import com.jeffdisher.october.types.CreatureEntity;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.FacingDirection;
import com.jeffdisher.october.types.IEntityAction;
import com.jeffdisher.october.types.MutableCreature;
import com.jeffdisher.october.types.TickProcessingContext;
import com.jeffdisher.october.utils.Assert;


/**
 * Handles the special-case of a creature crawling over the edge at the top of a vertical climb, since that is a
 * special-case.
 * Ultimately, this only ever creates a single action and is then replaced.
 */
public class PlanCrawlAroundCorner implements CreatureEntity.IMovementPlan
{
	// The full plan, starting with the location where this plan ends.
	private final List<PathLocation> _fullPlan;
	// The ID of the entity this creature is currently targeting (or NO_TARGET_ENTITY_ID if none).
	private final int _targetEntityId;
	// The last location of the target which was used to determine the movementPlan (can be null if we have no target or
	// aren't tracking the current one).
	private final EntityLocation _targetPreviousLocation;
	// The location the plan uses as an in-between step to validate logic.
	private final EntityLocation _firstDestination;
	// The face we are crawling along, at the beginning.
	private final FacingDirection _startingStandingDirection;
	// The location the plan wants to reach before switching to the next plan.
	private final EntityLocation _secondDestination;
	// The face we are crawling along, at the end.
	private final FacingDirection _endingStandingDirection;

	public PlanCrawlAroundCorner(List<PathLocation> path
		, int targetEntityId
		, EntityLocation targetPreviousLocation
		, EntityLocation firstDestination
		, FacingDirection startingStandingDirection
		, EntityLocation secondDestination
		, FacingDirection endingStandingDirection
	)
	{
		// We expect the full plan to start where this call ends.
		Assert.assertTrue(PathLocation.forEntityBase(secondDestination).equals(path.get(0)));
		
		_fullPlan = path;
		_targetEntityId = targetEntityId;
		_targetPreviousLocation = targetPreviousLocation;
		_firstDestination = firstDestination;
		_startingStandingDirection = startingStandingDirection;
		_secondDestination = secondDestination;
		_endingStandingDirection = endingStandingDirection;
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
		EntityActionCrawlAroundCorner action = new EntityActionCrawlAroundCorner(_firstDestination
			, _startingStandingDirection
			, _secondDestination
			, _endingStandingDirection
			, mutable.newYaw
			, mutable.newPitch
		);
		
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
		if (mutable.newLocation.equals(_secondDestination))
		{
			// We are done so request the helper to build us a new plan with whatever we have left.
			// Note that we aren't against a wall in this case.
			mutable.movementPlan = CrawlingPlanHelpers.buildPlan(mutable.newLocation, mutable.newType.volume().width(), _fullPlan, _endingStandingDirection, _targetEntityId, _targetPreviousLocation);
		}
	}

	@Override
	public String toString()
	{
		int size = _fullPlan.size() - 1;
		return String.format("PlanCrawlAroundCorner(%s starting %s, %s ending %s): followed by %d", _firstDestination, _startingStandingDirection, _secondDestination, _endingStandingDirection, size);
	}
}
