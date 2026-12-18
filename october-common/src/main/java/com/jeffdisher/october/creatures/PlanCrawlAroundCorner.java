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
	private final FacingDirection _startingWall;

	public PlanCrawlAroundCorner(List<PathLocation> path
		, int targetEntityId
		, EntityLocation targetPreviousLocation
		, EntityLocation targetDestination
		, FacingDirection startingWall
	)
	{
		// The path cannot be empty.
		Assert.assertTrue((null == path) || !path.isEmpty());
		
		_remainingPlan = path;
		_targetEntityId = targetEntityId;
		_targetPreviousLocation = targetPreviousLocation;
		_targetDestination = targetDestination;
		_startingWall = startingWall;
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
		// This one is very simple, just determine the 2 locations to pass to the action.
		EntityLocation baseLocation = mutable.newLocation;
		
		// We first slide up.
		EntityLocation firstBaseLocation = new EntityLocation(baseLocation.x(), baseLocation.y(), _targetDestination.z());
		
		return new EntityActionCrawlAroundCorner(firstBaseLocation
			, _startingWall
			, _targetDestination
			, FacingDirection.DOWN
			, mutable.newYaw
			, mutable.newPitch
		);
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
			// Note that we aren't against a wall in this case.
			// A plan never ends with this plan type.
			Assert.assertTrue(null != _remainingPlan);
			mutable.movementPlan = CrawlingPlanHelpers.buildPlan(mutable.newLocation, mutable.newType.volume().width(), _remainingPlan, null, _targetEntityId, _targetPreviousLocation);
		}
	}

	@Override
	public String toString()
	{
		int size = (null != _remainingPlan) ? _remainingPlan.size() : 0;
		return String.format("PlanCrawlAroundCorner(%s starting %s): followed by %d", _targetDestination, _startingWall, size);
	}
}
