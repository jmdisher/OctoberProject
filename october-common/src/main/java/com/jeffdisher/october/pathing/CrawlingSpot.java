package com.jeffdisher.october.pathing;


/**
 * The implementation of ASpot which handles the path-finding case of crawling.
 */
public class CrawlingSpot extends PathFinder.ASpot
{
	public final CrawlingSpot previousSpot;
	public final boolean isOnGround;
	public final boolean canConsiderWestWall;
	public final boolean canConsiderEastWall;
	public final boolean canConsiderSouthWall;
	public final boolean canConsiderNorthWall;

	public CrawlingSpot(PathLocation location
		, float distance
		, CrawlingSpot previousSpot
		, boolean isOnGround
		, boolean canConsiderWestWall
		, boolean canConsiderEastWall
		, boolean canConsiderSouthWall
		, boolean canConsiderNorthWall
	)
	{
		super(location, distance);
		this.previousSpot = previousSpot;
		this.isOnGround = isOnGround;
		this.canConsiderWestWall = canConsiderWestWall;
		this.canConsiderEastWall = canConsiderEastWall;
		this.canConsiderSouthWall = canConsiderSouthWall;
		this.canConsiderNorthWall = canConsiderNorthWall;
	}
}
