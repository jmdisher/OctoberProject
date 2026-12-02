package com.jeffdisher.october.creatures;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.jeffdisher.october.actions.EntityActionReceiveTrade;
import com.jeffdisher.october.aspects.Environment;
import com.jeffdisher.october.aspects.TradingRegistry;
import com.jeffdisher.october.data.BlockProxy;
import com.jeffdisher.october.logic.EntityCollection;
import com.jeffdisher.october.logic.PropagationHelpers;
import com.jeffdisher.october.logic.PropertyHelpers;
import com.jeffdisher.october.logic.SpatialHelpers;
import com.jeffdisher.october.net.CodecHelpers;
import com.jeffdisher.october.types.AbsoluteLocation;
import com.jeffdisher.october.types.Block;
import com.jeffdisher.october.types.CreatureEntity;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.EntityType;
import com.jeffdisher.october.types.EntityVolume;
import com.jeffdisher.october.types.EventRecord;
import com.jeffdisher.october.types.FacingDirection;
import com.jeffdisher.october.types.FixedRegion;
import com.jeffdisher.october.types.IMutableMinimalEntity;
import com.jeffdisher.october.types.Item;
import com.jeffdisher.october.types.ItemSlot;
import com.jeffdisher.october.types.Items;
import com.jeffdisher.october.types.MinimalEntity;
import com.jeffdisher.october.types.MutableCreature;
import com.jeffdisher.october.types.NonStackableItem;
import com.jeffdisher.october.types.TickProcessingContext;
import com.jeffdisher.october.utils.Assert;


public class ExtensionVillager implements EntityType.IExtension
{
	/**
	 * When deciding whether or not to attempt entering love mode, this is the village size which a villager will
	 * consider "full" and not needing any more.
	 */
	public static final int MINIMUM_VILLAGE_SIZE = 10;
	/**
	 * When a villager is trying to enter love mode, it needs to eat food.  This is the food value threshold required to
	 * trigger love mode.
	 */
	public static final int FOOD_VALUE_TO_LOVE_MODE = 200;
	/**
	 * The horizontal distance from their current location a villager will search for their "home door".
	 * Using 10 and 2 gives us a 21*21*5 volume.
	 */
	public static final int DOOR_SEARCH_HORIZONTAL = 10;
	/**
	 * The vertical distance from their current location a villager will search for their "home door".
	 * Using 10 and 2 gives us a 21*21*5 volume.
	 */
	public static final int DOOR_SEARCH_VERTICAL = 2;
	/**
	 * The day light level a villager should see as a cue to go outside for the day.
	 */
	public static final float LIGHT_DAY = 0.8f;
	/**
	 * The day light level a villager should see as a cue to go inside for the night.
	 */
	public static final float LIGHT_NIGHT = 0.2f;

	private final CommonBreedingLogic _breeding;

	public ExtensionVillager()
	{
		_breeding = new CommonBreedingLogic((Object embeddedData) -> {
			Data data = (Data)embeddedData;
			return data.breeding;
		});
	}
	
	@Override
	public Data buildDefaultExtendedData(long gameTimeMillis)
	{
		// By default, the profession is null since we base it on our surroundings.
		return new Data(null
			, Map.of()
			, _breeding.buildDefault()
			, 0
			
			, null
			, false
			, null
		);
	}

	@Override
	public Object readExtendedData(ByteBuffer buffer, long gameTimeMillis)
	{
		// We store the profession as the ID, but an empty string will be null.
		String professionId = CodecHelpers.readString(buffer);
		TradingRegistry.Profession profession = (0 == professionId.length())
			? null
			: Environment.getShared().trading.getProfessionById(professionId)
		;
		
		// Then, we read the size of the map (these are small, so just a byte).
		byte size = buffer.get();
		Map<Item, Integer> map = new HashMap<>();
		for (byte i = 0; i < size; ++i)
		{
			Item item = CodecHelpers.readItem(buffer);
			Assert.assertTrue(null != item);
			
			int count = buffer.getInt();
			Assert.assertTrue(count > 0);
			
			Object old = map.put(item, count);
			Assert.assertTrue(null == old);
		}
		
		// We do store the breeding data, but that is a common external type.
		CommonBreedingLogic.Data breeding = _breeding.readData(buffer, gameTimeMillis);
		
		int foodValueInStomach = buffer.getInt();
		
		// We never store the item we want to purchase since it depends on the movement plan.
		Item itemToPurchase = null;
		// Assume we are in night mode with no known door.
		boolean hasHandledChangeToDay = false;
		AbsoluteLocation homeDoorLocation = null;
		
		return new Data(profession
			, Collections.unmodifiableMap(map)
			, breeding
			, foodValueInStomach
			
			, itemToPurchase
			, hasHandledChangeToDay
			, homeDoorLocation
		);
	}

	@Override
	public void writeExtendedData(ByteBuffer buffer, Object extendedData, long gameTimeMillis)
	{
		Data safe = (Data)extendedData;
		String professionId = (null != safe.profession)
			? safe.profession.id()
			: ""
		;
		CodecHelpers.writeString(buffer, professionId);
		
		byte size = (byte)safe.inventory.size();
		buffer.put(size);
		for (Map.Entry<Item, Integer> ent : safe.inventory.entrySet())
		{
			CodecHelpers.writeItem(buffer, ent.getKey());
			int count = ent.getValue();
			Assert.assertTrue(count > 0);
			buffer.putInt(count);
		}
		
		// We do store the common breeding data, though.
		_breeding.writeData(buffer, safe.breeding, gameTimeMillis);
		
		buffer.putInt(safe.foodValueInStomach);
		
		// All other data is ephemeral so we don't persist it.
		// -Item itemToPurchase
	}

	@Override
	public EntityType.TargetEntity findDeliberateTarget(MutableCreature creature, TickProcessingContext context, EntityCollection entityCollection)
	{
		EntityType.TargetEntity newTarget;
		if (_breeding.isMutableInLoveMode(creature))
		{
			newTarget = _breeding.findBreedingPartner(creature, entityCollection);
		}
		else
		{
			// First, we need to see if we should move due to time of day.
			EntityLocation timeOfDayTarget = _findTimeOfDayTarget(creature, context);
			if (null != timeOfDayTarget)
			{
				// This is the special case where we package a target without an entity.
				newTarget = new EntityType.TargetEntity(CreatureEntity.NO_TARGET_ENTITY_ID, timeOfDayTarget);
			}
			else
			{
				// NOTE:  This will update the internal data object if it chooses something to buy.
				newTarget = _findTradingTarget(creature, entityCollection);
			}
		}
		
		return newTarget;
	}

	@Override
	public boolean isTargetValid(MutableCreature creature, EntityCollection entityCollection)
	{
		int targetId = creature.movementPlan.targetEntityId();
		Assert.assertTrue(CreatureEntity.NO_TARGET_ENTITY_ID != targetId);
		
		boolean isValid = false;
		if (_breeding.isMutableInLoveMode(creature))
		{
			// We must be looking at a partner so make sure that they are here and still in breeding mode.
			CreatureEntity partner = entityCollection.getCreatureById(targetId);
			if (null != partner)
			{
				isValid = _breeding.isCreatureInLoveMode(partner);
			}
			else
			{
				isValid = false;
			}
		}
		else
		{
			CreatureEntity target = entityCollection.getCreatureById(targetId);
			if (null != target)
			{
				// It is still valid if it still has the item we want to buy.
				Data safe = (Data)creature.newExtendedData;
				Data other = (Data)target.extendedData();
				Set<Item> otherInventoryItems = other.inventory.keySet();
				isValid = otherInventoryItems.contains(safe.itemToPurchase);
			}
		}
		
		return isValid;
	}

	@Override
	public boolean didTakeSpecialAction(MutableCreature creature, TickProcessingContext context, EntityCollection entityCollection)
	{
		boolean didTakeAction = _handleLateBoundProfession(creature, entityCollection);
		
		if (!didTakeAction)
		{
			// Try any breeding-related actions.
			didTakeAction = _tryBreedingSpecialAction(creature, context, entityCollection);
		}
		
		if (!didTakeAction)
		{
			// See if we can craft something.
			didTakeAction = _tryCraftSpecialAction(creature, context);
		}
		
		if (!didTakeAction)
		{
			// See if we wanted to buy something from another villager.
			didTakeAction = _tryBuySpecialAction(creature, context, entityCollection);
		}
		
		if (!didTakeAction)
		{
			// If we have nothing better to do, and our next action cooldown is done, see if we should decay anything we over-produced.
			didTakeAction = _tryDecaySpecialAction(creature);
		}
		
		return didTakeAction;
	}

	@Override
	public boolean setCreaturePregnant(MutableCreature creature, EntityLocation sireLocation, long gameTimeMillis)
	{
		boolean didBecomePregnant = false;
		CommonBreedingLogic.Data dataIfChanged = _breeding.setCreaturePregnant(creature, sireLocation, gameTimeMillis);
		if (null != dataIfChanged)
		{
			Data data = (Data) creature.newExtendedData;
			creature.newExtendedData = DataBuilder.existing(data).breeding(dataIfChanged).finish();
			didBecomePregnant = true;
		}
		return didBecomePregnant;
	}

	@Override
	public boolean shouldDespawn(MutableCreature creature, TickProcessingContext context)
	{
		// Villagers never automatically despawn.
		return false;
	}

	@Override
	public boolean canApplyItemToCreature(MinimalEntity creature, Item itemType, long gameTimeMillis)
	{
		// We don't do direct item application to villagers.
		return false;
	}

	@Override
	public boolean applyItemToCreature(MutableCreature creature, Item itemType, long gameTimeMillis)
	{
		// We don't do direct item application to villagers.
		return false;
	}

	@Override
	public void applyInjuryVector(IMutableMinimalEntity instance, EntityLocation vector)
	{
		// We know that this is a creature.
		((MutableCreature)instance).storeInjuryVector(vector);
	}

	@Override
	public boolean isEquivalentPersistentExtendedData(Object extendedData1, Object extendedData2)
	{
		Data safe1 = (Data)extendedData1;
		Data safe2 = (Data)extendedData2;
		
		// We only compare the data we serialize.
		boolean isEquivalent;
		if (safe1 == safe2)
		{
			// Pointer-match is always equivalent.
			isEquivalent = true;
		}
		else
		{
			// These are equivalent if all PERSISTENT sub-elements pointer-match.
			isEquivalent = (safe1.profession == safe2.profession)
				&& (safe1.inventory == safe2.inventory)
				&& (safe1.breeding == safe2.breeding)
				&& (safe1.foodValueInStomach == safe2.foodValueInStomach)
			;
		}
		return isEquivalent;
	}

	@Override
	public CreatureEntity.IMovementPlan chainMovementPlan(TickProcessingContext context, MutableCreature creature)
	{
		// The villager uses the chain feature to pass through their door when they get home for the night or want to leave in the morning.
		// First, we need to check if we are currently on either side of the home door (as reaching the door is the only case we care about).
		// Second, we need to check the time of day and determine if we should be going home of leaving home.
		// (note that we don't use the same thresholds we do to trigger the mode switch, just 0.5).
		CreatureEntity.IMovementPlan newPlan = null;
		
		// We require a valid door.
		Data data = _validateDoorLocation(creature, context, (Data)creature.newExtendedData);
		if (null != data.homeDoorLocation)
		{
			// Check if we are on either side of the door.
			AbsoluteLocation currentLocation = creature.newLocation.getBlockLocation();
			AbsoluteLocation outside = _findOutsideLocation(context, data);
			AbsoluteLocation inside = _findInsideLocation(context, data);
			float skyLight = PropagationHelpers.skyLightMultiplier(context.currentTick, context.config.ticksPerDay, context.config.dayStartTick);
			
			if (currentLocation.equals(outside))
			{
				// We are outside, so check if we should be heading home.
				// This requires that we haven't yet cleared hasHandledChangeToDay and that it is still night.
				if (data.hasHandledChangeToDay && (skyLight <= 0.5f))
				{
					// We should go through the door.
					Environment env = Environment.getShared();
					Block doorBlock = env.blocks.fromItem(env.items.getItemById("op.door"));
					// (we will just use the base of the block since that will always clear the door block)
					EntityLocation insideBase = inside.toEntityLocation();
					newPlan = new PlanThroughDoor(insideBase, data.homeDoorLocation, doorBlock);
				}
				else if (!data.hasHandledChangeToDay)
				{
					// We can now say that we handled the change to day by walking outside.
					creature.newExtendedData = DataBuilder.existing(data).handledDay(true).finish();
				}
			}
			else if (currentLocation.equals(inside))
			{
				// We are inside, so check if we should be leaving for the day.
				// This requires that we haven't yet set hasHandledChangeToDay and that it is still day.
				if (!data.hasHandledChangeToDay && (skyLight >= 0.5f))
				{
					// We should go through the door.
					Environment env = Environment.getShared();
					Block doorBlock = env.blocks.fromItem(env.items.getItemById("op.door"));
					// (we will just use the base of the block since that will always clear the door block)
					EntityLocation outsideBase = outside.toEntityLocation();
					newPlan = new PlanThroughDoor(outsideBase, data.homeDoorLocation, doorBlock);
				}
				else if (data.hasHandledChangeToDay)
				{
					// We can now say that we handled the change to night by walking inside.
					creature.newExtendedData = DataBuilder.existing(data).handledDay(false).finish();
				}
			}
		}
		
		return newPlan;
	}

	/**
	 * The number of coins a villager should return when it buys itemSlotForVillagerToBuy, 0 if it didn't buy it.
	 * NOTE:  This call modifies villager.
	 * 
	 * @param env The environment.
	 * @param villager The mutable villager (can be modified by this call).
	 * @param itemSlotForVillagerToBuy The item slot containing the item we want the villager to buy.
	 * @return The number of coins to return if the trade was accepted, 0 if it should be rejected.
	 */
	public int coinsToReturnForVillagerBuyTrade(Environment env, MutableCreature villager, ItemSlot itemSlotForVillagerToBuy)
	{
		ExtensionVillager.Data data = (ExtensionVillager.Data) villager.newExtendedData;
		TradingRegistry.Profession profession = data.profession();
		Item itemTypeToBuy = itemSlotForVillagerToBuy.getType();
		
		// This is only called from an internal action, so it must be a valid buy offer.
		Assert.assertTrue(profession.buyOffers().containsKey(itemTypeToBuy));
		
		// Just check that we are within limits.
		int inventoryLimit = profession.targetInventory().get(itemTypeToBuy);
		int currentCount = data.inventory().getOrDefault(itemTypeToBuy, 0);
		int coinsToReturn;
		if (currentCount < inventoryLimit)
		{
			// Update our inventory.
			Map<Item, Integer> newInventory = new HashMap<>(data.inventory());
			newInventory.put(itemTypeToBuy, currentCount + 1);
			villager.newExtendedData = DataBuilder.existing(data).inventory(newInventory).finish();
			
			// Send back the coins.
			coinsToReturn = profession.buyOffers().get(itemTypeToBuy);
		}
		else
		{
			// We return 0 coins on error.
			coinsToReturn = 0;
		}
		return coinsToReturn;
	}

	/**
	 * The item slot a villager should send back to the buyer or an item it has just sold, or null if it couldn't sell
	 * the itemToRequest item.
	 * 
	 * @param env The environment.
	 * @param villager The mutable villager (can be modified by this call).
	 * @param itemToRequest The item type requested.
	 * @param coinsProvided The number of coins provided.
	 * @return The item to send back, if the trade is a success, or null if the trade should be rejected.
	 */
	public ItemSlot purchaseToReturnForVillagerSellTrade(Environment env, MutableCreature villager, Item itemToRequest, int coinsProvided)
	{
		ExtensionVillager.Data data = (ExtensionVillager.Data) villager.newExtendedData;
		TradingRegistry.Profession profession = data.profession();
		
		// This is only called from an internal action, so it must be a valid sell offer.
		Assert.assertTrue(profession.sellOffers().containsKey(itemToRequest));
		
		// The caller should have validated that they sent the right number of coins.
		Assert.assertTrue(coinsProvided == profession.sellOffers().get(itemToRequest));
		
		// Just check that we have one to sell.
		int currentCount = data.inventory().getOrDefault(itemToRequest, 0);
		ItemSlot toReturn;
		if (currentCount > 0)
		{
			int newCount = currentCount - 1;
			Map<Item, Integer> newInventory = new HashMap<>(data.inventory());
			if (newCount > 0)
			{
				newInventory.put(itemToRequest, currentCount - 1);
			}
			else
			{
				newInventory.remove(itemToRequest);
			}
			villager.newExtendedData = DataBuilder.existing(data).inventory(newInventory).finish();
			
			// Package up what we should send them.
			if (env.durability.isStackable(itemToRequest))
			{
				Items stack = new Items(itemToRequest, 1);
				toReturn = ItemSlot.fromStack(stack);
			}
			else
			{
				NonStackableItem nonStack = PropertyHelpers.newItemWithDefaults(env, itemToRequest);
				toReturn = ItemSlot.fromNonStack(nonStack);
			}
		}
		else
		{
			// Our supply is exhausted (probably due to a race) so we will fail.
			toReturn = null;
		}
		return toReturn;
	}

	/**
	 * Stores items into a villager's inventory, but only if it is something the villager can buy.
	 * 
	 * @param env The environment.
	 * @param villager The mutable villager (will be modified by this call).
	 * @param itemType The item type to store one of.
	 */
	public void storeItemsToVillagerInventory(Environment env, MutableCreature villager, Item itemType)
	{
		ExtensionVillager.Data data = (ExtensionVillager.Data) villager.newExtendedData;
		TradingRegistry.Profession profession = data.profession();
		
		// This must be something we are trying to buy if we bought it from another villager.
		Assert.assertTrue(profession.buyOffers().containsKey(itemType));
		
		// Store it in our inventory.
		Map<Item, Integer> inventory = data.inventory();
		int oldCount = inventory.getOrDefault(itemType, 0);
		int newCount = oldCount + 1;
		
		// The profession is read-only so rebuild its map.
		Map<Item, Integer> newMap = new HashMap<>(inventory);
		newMap.put(itemType, newCount);
		
		// If this is a response to a buy request, we would have already cleared that when we sent it.
		villager.newExtendedData = DataBuilder.existing(data).inventory(newMap).finish();
	}


	private static TradingRegistry.Profession _selectDefaultProfession(EntityCollection entityCollection
		, EntityType type
		, EntityLocation location
	)
	{
		Environment env = Environment.getShared();
		Map<TradingRegistry.Profession, Integer> existingCount = new HashMap<>();
		for (TradingRegistry.Profession prof : env.trading.getAllProfessions())
		{
			existingCount.put(prof, 0);
		}
		
		float vision = type.viewDistance();
		EntityLocation base = location.getRelative(-vision, -vision, -vision);
		EntityLocation edge = location.getRelative(vision, vision, vision);
		entityCollection.walkAlignedCreatureTypeIntersections(base, edge, type, (CreatureEntity creature) -> {
			// This is also a villager so consider its profession.
			Data other = (Data) creature.extendedData();
			if (null != other.profession)
			{
				int count = existingCount.get(other.profession);
				existingCount.put(other.profession, count + 1);
			}
		});
		
		// Just pick the first one with the lowest count (we may want to randomize this in the future to avoid all the villagers in a cuboid making the same decision).
		TradingRegistry.Profession choice = null;
		int threshold = Integer.MAX_VALUE;
		for (Map.Entry<TradingRegistry.Profession, Integer> ent : existingCount.entrySet())
		{
			int weight = ent.getValue();
			if (weight < threshold)
			{
				choice = ent.getKey();
				threshold = weight;
			}
		}
		Assert.assertTrue(null != choice);
		return choice;
	}

	private TradingRegistry.TradeCraft _findCraftToRun(TradingRegistry.Profession profession
		, Map<Item, Integer> inventory
	)
	{
		TradingRegistry.TradeCraft chosenCraft = null;
		Map<Item, Integer> target = profession.targetInventory();
		for (TradingRegistry.TradeCraft craft : profession.crafts())
		{
			// If none of the outputs are currently full, we can try this one.
			boolean shouldTry = true;
			for (Item output : craft.outputs().keySet())
			{
				if (inventory.getOrDefault(output, 0) >= target.get(output))
				{
					shouldTry = false;
					break;
				}
			}
			if (shouldTry)
			{
				// So long as none of the requirements are missing, we will choose this one.
				shouldTry = _canCraft(inventory, craft);
				if (shouldTry)
				{
					chosenCraft = craft;
					break;
				}
			}
		}
		return chosenCraft;
	}

	private Map<Item, Integer> _applyCraftToInventory(TradingRegistry.TradeCraft chosenCraft
		, Map<Item, Integer> inventory
	)
	{
		Map<Item, Integer> mutable = new HashMap<>(inventory);
		for (Map.Entry<Item, Integer> elt : chosenCraft.inputs().entrySet())
		{
			Item key = elt.getKey();
			int count = mutable.get(key) - elt.getValue();
			if (count > 0)
			{
				mutable.put(key, count);
			}
			else
			{
				mutable.remove(key);
			}
		}
		for (Map.Entry<Item, Integer> elt : chosenCraft.outputs().entrySet())
		{
			Item key = elt.getKey();
			int count = mutable.getOrDefault(key, 0) + elt.getValue();
			mutable.put(key, count);
		}
		return Collections.unmodifiableMap(mutable);
	}

	private boolean _canCraft(Map<Item, Integer> inventory, TradingRegistry.TradeCraft craft)
	{
		boolean canCraft = true;
		for (Map.Entry<Item, Integer> elt : craft.inputs().entrySet())
		{
			Item key = elt.getKey();
			int requirement = elt.getValue();
			if (inventory.getOrDefault(key, 0) < requirement)
			{
				// We can't do this one.
				canCraft = false;
				break;
			}
		}
		return canCraft;
	}

	private EntityType.TargetEntity _findTradingTarget(MutableCreature creature, EntityCollection entityCollection)
	{
		// We will choose a deliberate path if there is something we want to buy from another villager, and we find one selling it.
		// Note that "want to buy" is defined in a somewhat complex way:
		// -we have 0 of something we normally sell
		// -we don't have all of the ingredients required to craft it
		// -there is a villager in view distance who sells one of the missing ingredients and has some
		Data safe = (Data)creature.newExtendedData;
		
		// Check if we are missing anything we want to sell (profession can be null if not initialized).
		TradingRegistry.Profession profession = safe.profession;
		Map<Item, Integer> inventory = safe.inventory;
		Set<Item> itemsForSale = (null != profession)
			? profession.sellOffers().keySet()
			: Set.of()
		;
		List<TradingRegistry.TradeCraft> crafts = (null != profession)
			? profession.crafts()
			: List.of()
		;
		
		Set<Item> itemsWeCouldRequest = new HashSet<>();
		for (Item forSale : itemsForSale)
		{
			if (!inventory.containsKey(forSale))
			{
				// We are missing this item so see what we need to craft it.
				for (TradingRegistry.TradeCraft craft : crafts)
				{
					for (Map.Entry<Item, Integer> elt : craft.inputs().entrySet())
					{
						Item requirement = elt.getKey();
						if (inventory.getOrDefault(requirement, 0) < elt.getValue())
						{
							// We don't have enough of these to craft so see if we can buy one.
							itemsWeCouldRequest.add(requirement);
						}
					}
				}
			}
		}
		
		EntityType.TargetEntity target = null;
		if (!itemsWeCouldRequest.isEmpty())
		{
			Item[] itemToBuy = new Item[1];
			
			target = entityCollection.findClosestCreatureOfMatchedTypeInViewDistance(creature, (CreatureEntity entity) -> {
				// This is a villager so see if they are selling any of the objects we need and if they have them in stock.
				Data data = (Data)entity.extendedData();
				Set<Item> otherInventoryItems = data.inventory.keySet();
				// If this entity is new, it might not have a profession yet.
				Set<Item> otherSales = (null != data.profession)
					? data.profession.sellOffers().keySet()
					: Set.of()
				;
				
				// We will target the closest villager which has anything we want to buy.
				boolean canBuyFromTarget = false;
				for (Item item : otherSales)
				{
					if (itemsWeCouldRequest.contains(item) && otherInventoryItems.contains(item))
					{
						// We want to buy from this target so remember which item we want to buy.
						canBuyFromTarget = true;
						itemToBuy[0] = item;
						break;
					}
				}
				return canBuyFromTarget;
			});
			
			if (null != itemToBuy[0])
			{
				creature.newExtendedData = DataBuilder.existing(safe).purchase(itemToBuy[0]).finish();
			}
		}
		
		return target;
	}

	private boolean _handleLateBoundProfession(MutableCreature creature, EntityCollection entityCollection)
	{
		boolean didTakeAction = false;
		
		// Handle that special start-up case where the profession is selected late.
		Data data = (Data) creature.newExtendedData;
		if (null == data.profession)
		{
			// We can't have taken breeding actions if we have no profession.
			Assert.assertTrue(!didTakeAction);
			
			TradingRegistry.Profession choice = _selectDefaultProfession(entityCollection, creature.newType, creature.newLocation);
			creature.newExtendedData = DataBuilder.existing(data).profession(choice).finish();
			didTakeAction = true;
		}
		return didTakeAction;
	}

	private boolean _tryBreedingSpecialAction(MutableCreature creature
		, TickProcessingContext context
		, EntityCollection entityCollection
	)
	{
		// Breeding logic requires a few checks:
		// 1) Default checks from the common breeding idioms around spawning and potentially impregnation.
		// 2) If not in love mode but able to enter love mode and the villager population in view is low, try to eat something.
		
		// Check the usual idioms.
		CommonBreedingLogic.Data ifChanged = _breeding.spawnOffspring(context, creature);
		if (null == ifChanged)
		{
			ifChanged = _breeding.impregnateTarget(context, entityCollection, creature);
		}
		if (null != ifChanged)
		{
			Data data = (Data) creature.newExtendedData;
			creature.newExtendedData = DataBuilder.existing(data).breeding(ifChanged).finish();
		}
		boolean didTakeAction = (null != ifChanged);
		
		if (!didTakeAction)
		{
			// Check if we need to apply some villager-specific logic here to check local population and try to eat.
			if (_breeding.canEnterLoveMode(MinimalEntity.fromCreature(creature.freeze()), context.currentTickTimeMillis))
			{
				Environment env = Environment.getShared();
				EntityType type = creature.newType;
				EntityType offspringType = env.creatures.getOffspringType(type);
				int[] outVillagerCount = new int[1];
				
				// We want to count the number of both villagers and young villagers nearby so we will use the axis-aligned count (square search, not circular).
				EntityVolume villagerVolume = type.volume();
				EntityLocation sourceEyeLocation = SpatialHelpers.getEntityEye(creature);
				float viewDistance = type.viewDistance();
				EntityLocation base = sourceEyeLocation.getRelative(-viewDistance, -viewDistance, -viewDistance);
				EntityLocation edge = sourceEyeLocation.getRelative(villagerVolume.width() + viewDistance, villagerVolume.width() + viewDistance, villagerVolume.height() + viewDistance);
				entityCollection.walkAlignedCreatureTypeIntersections(base, edge, type, (CreatureEntity entity) -> {
					outVillagerCount[0] += 1;
				});
				entityCollection.walkAlignedCreatureTypeIntersections(base, edge, offspringType, (CreatureEntity entity) -> {
					outVillagerCount[0] += 1;
				});
				
				// If the population is too low, try to eat.
				if (outVillagerCount[0] < MINIMUM_VILLAGE_SIZE)
				{
					// If we have any food in our inventory, eat until we enter love mode or run out.
					Data data = (Data) creature.newExtendedData;
					Map<Item, Integer> inventory = data.inventory;
					Map<Item, Integer> newInventory = new HashMap<>();
					
					int foodValueInStomach = data.foodValueInStomach;
					CommonBreedingLogic.Data updated = null;
					for (Map.Entry<Item, Integer> elt : inventory.entrySet())
					{
						Item key = elt.getKey();
						int itemCount = elt.getValue();
						if (null == updated)
						{
							int foodValue = env.foods.foodValue(key);
							if (foodValue > 0)
							{
								while ((itemCount > 0) && (null == updated))
								{
									foodValueInStomach += foodValue;
									itemCount -= 1;
									
									if (foodValueInStomach >= FOOD_VALUE_TO_LOVE_MODE)
									{
										foodValueInStomach -= FOOD_VALUE_TO_LOVE_MODE;
										updated = _breeding.enterLoveMode(creature, context.currentTickTimeMillis);
										Assert.assertTrue(null != updated);
									}
								}
							}
						}
						if (itemCount > 0)
						{
							newInventory.put(key, itemCount);
						}
					}
					
					// If we changed anything, write this back.
					if ((null != updated) || (foodValueInStomach > data.foodValueInStomach))
					{
						CommonBreedingLogic.Data breeding = (null != updated)
							? updated
							: data.breeding
						;
						creature.newExtendedData = DataBuilder.existing(data)
							.inventory(newInventory)
							.breeding(breeding)
							.foodValue(foodValueInStomach)
							.finish()
						;
						didTakeAction = true;
					}
				}
			}
		}
		return didTakeAction;
	}

	private boolean _tryCraftSpecialAction(MutableCreature creature
		, TickProcessingContext context
	)
	{
		Data data = (Data) creature.newExtendedData;
		TradingRegistry.Profession profession = data.profession;
		Map<Item, Integer> inventory = data.inventory;
		
		// Check the profession's crafting recipes and see if we can and should complete any of them (we will only choose one).
		TradingRegistry.TradeCraft chosenCraft = _findCraftToRun(profession, inventory);
		if (null != chosenCraft)
		{
			inventory = _applyCraftToInventory(chosenCraft, inventory);
			
			// We will generate a crafting event for this, too.
			context.eventSink.post(new EventRecord(EventRecord.Type.CRAFT_IN_INVENTORY_COMPLETE
				, EventRecord.Cause.NONE
				, creature.getLocation().getBlockLocation()
				, creature.getId()
				, creature.getId()
			));
		}
		
		creature.newExtendedData = DataBuilder.existing(data)
			.profession(profession)
			.inventory(inventory)
			.finish()
		;
		
		boolean didTakeAction = (null != chosenCraft);
		return didTakeAction;
	}

	private boolean _tryBuySpecialAction(MutableCreature creature
		, TickProcessingContext context
		, EntityCollection entityCollection
	)
	{
		boolean didTakeAction = false;
		
		Data data = (Data) creature.newExtendedData;
		if (null != data.itemToPurchase)
		{
			// If they are no longer our target, drop the purchase plan.
			int targetId = creature.movementPlan.targetEntityId();
			if (CreatureEntity.NO_TARGET_ENTITY_ID != targetId)
			{
				// If we are close enough to send the purchase request, do that and clear the purchase plan.
				CreatureEntity target = entityCollection.getCreatureById(targetId);
				
				EntityLocation sourceEyeLocation = SpatialHelpers.getEntityEye(creature);
				FixedRegion region = FixedRegion.fromCreature(target);
				float distance = SpatialHelpers.distanceFromLocationToRegion(sourceEyeLocation, region);
				float actionDistance = creature.getType().actionDistance();
				
				if (distance <= actionDistance)
				{
					// Send the trade request.
					Data other = (Data) target.extendedData();
					int coins = 0;
					for (Map.Entry<Item, Integer> elt : other.profession.sellOffers().entrySet())
					{
						if (data.itemToPurchase == elt.getKey())
						{
							coins = elt.getValue();
							break;
						}
					}
					// We already decided they could sell us this item.
					Assert.assertTrue(coins > 0);
					Item coin = Environment.getShared().items.getItemById("op.coin");
					ItemSlot sentItems = ItemSlot.fromStack(new Items(coin, coins));
					EntityActionReceiveTrade action = new EntityActionReceiveTrade(sentItems, data.itemToPurchase, creature.getId());
					context.newChangeSink.creature(targetId, action);
					
					// We can now clear the target and crafting purchase plan.
					creature.movementPlan = null;
					// TODO:  Remove this reset of the movement plan once the call into this is split into a different path.
					creature.nextMovementPlanMillis = context.currentTickTimeMillis + CreatureMovementHelpers.MINIMUM_MILLIS_TO_ACTION;
					creature.newExtendedData = DataBuilder.existing(data).purchase(null).finish();
					didTakeAction = true;
				}
			}
			else
			{
				creature.newExtendedData = DataBuilder.existing(data).purchase(null).finish();
			}
		}
		return didTakeAction;
	}

	private boolean _tryDecaySpecialAction(MutableCreature creature)
	{
		Data data = (Data) creature.newExtendedData;
		TradingRegistry.Profession profession = data.profession;
		Map<Item, Integer> inventory = data.inventory;
		
		// Check if we have more than the sale unit of any of our crafting outputs and decay it.
		// (this is to avoid an economic problem where the villagers would eventually fill and their inventories but,
		// due to their profit, would also control all the coins - essentially a liquidity crisis)
		Item toDecay = null;
		for (TradingRegistry.TradeCraft craft : profession.crafts())
		{
			for (Map.Entry<Item, Integer> craftOutput : craft.outputs().entrySet())
			{
				Item item = craftOutput.getKey();
				if (inventory.getOrDefault(item, 0) > craftOutput.getValue())
				{
					// We can decay this one.
					toDecay = item;
					break;
				}
			}
			if (null != toDecay)
			{
				break;
			}
		}
		
		boolean didTakeAction = false;
		if (null != toDecay)
		{
			Map<Item, Integer> mutable = new HashMap<>(inventory);
			
			// Get the existing value, knowing that it must be greater than 1, since there must be at least one output and we we will never decay to 0.
			int count = inventory.get(toDecay);
			Assert.assertTrue(count > 1);
			
			mutable.put(toDecay, count - 1);
			creature.newExtendedData = DataBuilder.existing(data).inventory(mutable).finish();
			didTakeAction = true;
		}
		return didTakeAction;
	}

	private EntityLocation _findTimeOfDayTarget(MutableCreature creature, TickProcessingContext context)
	{
		Data data = (Data) creature.newExtendedData;
		
		// We will check the sky light level to determine if we should consider this day, night, or twilight.
		// We will then check whether we last satisfied day or night location requirements to determine if we should
		// find our home door and navigate to the inside or outside of it.
		float skyLight = PropagationHelpers.skyLightMultiplier(context.currentTick, context.config.ticksPerDay, context.config.dayStartTick);
		boolean isDay = false;
		boolean isNight = false;
		if (skyLight >= LIGHT_DAY)
		{
			isDay = true;
		}
		else if (skyLight <= LIGHT_NIGHT)
		{
			isNight = true;
		}
		
		EntityLocation targetLocation = null;
		if (isDay && !data.hasHandledChangeToDay)
		{
			data = _validateDoorLocation(creature, context, data);
			
			// It has changed to day so pick a target on the inside of home door (the direction it is facing).  We will walk through in a chained move.
			AbsoluteLocation inside = _findInsideLocation(context, data);
			
			if (null != data.homeDoorLocation)
			{
				// Make sure that the inside block is air before choosing it.
				BlockProxy insideProxy = context.previousBlockLookUp.readBlock(inside);
				if ((null != insideProxy) && (Environment.getShared().special.AIR == insideProxy.getBlock()))
				{
					targetLocation = inside.toEntityLocation();
					
					// We will need to write back that we handled the day when we finished the chained action.
				}
				else
				{
					// Consider this handled since it is invalid.
					data = DataBuilder.existing(data).handledDay(isDay).finish();
				}
			}
			else
			{
				// There is no door so just say we are done.
				data = DataBuilder.existing(data).handledDay(isDay).finish();
			}
		}
		else if (isNight && data.hasHandledChangeToDay)
		{
			data = _validateDoorLocation(creature, context, data);
			
			// It has changed to night so pick a target on the outside of home door (the opposite of the facing direction).  We will walk through in a chained move.
			AbsoluteLocation outside = _findOutsideLocation(context, data);
			
			if (null != data.homeDoorLocation)
			{
				// Make sure that the outside block is air before choosing it.
				BlockProxy outsideProxy = context.previousBlockLookUp.readBlock(outside);
				if ((null != outsideProxy) && (Environment.getShared().special.AIR == outsideProxy.getBlock()))
				{
					targetLocation = outside.toEntityLocation();
					
					// We will need to write back that we unhandled the day when we finished the chained action.
				}
				else
				{
					// Consider this handled since it is invalid.
					data = DataBuilder.existing(data).handledDay(isDay).finish();
				}
			}
			else
			{
				// There is no door so just say we are done.
				data = DataBuilder.existing(data).handledDay(isDay).finish();
			}
		}
		
		// We might have changed the data so write it back (usually the same instance).
		creature.newExtendedData = data;
		return targetLocation;
	}

	private Data _validateDoorLocation(MutableCreature creature, TickProcessingContext context, Data data)
	{
		Environment env = Environment.getShared();
		Block doorBlock = env.blocks.fromItem(env.items.getItemById("op.door"));
		if (null == data.homeDoorLocation)
		{
			// Look up the door.
			AbsoluteLocation creatureFootLocation = creature.newLocation.getBlockLocation();
			AbsoluteLocation doorLocation = context.previousBlockLookUp.findFirstMatch(creatureFootLocation, DOOR_SEARCH_HORIZONTAL, DOOR_SEARCH_VERTICAL, doorBlock);
			if (null != doorLocation)
			{
				data = DataBuilder.existing(data).homeDoor(doorLocation).finish();
			}
		}
		else
		{
			// Validate the door.
			if (doorBlock != context.previousBlockLookUp.readBlock(data.homeDoorLocation).getBlock())
			{
				// Not a door so forget it.
				data = DataBuilder.existing(data).homeDoor(null).finish();
			}
		}
		return data;
	}

	private static AbsoluteLocation _findInsideLocation(TickProcessingContext context, Data data)
	{
		AbsoluteLocation inside = null;
		if (null != data.homeDoorLocation)
		{
			FacingDirection outFacing = context.previousBlockLookUp.readBlock(data.homeDoorLocation).getOrientation();
			FacingDirection inFacing = outFacing.rotateOrientation(FacingDirection.SOUTH);
			inside = inFacing.getOutputBlockLocation(data.homeDoorLocation);
		}
		return inside;
	}

	private static AbsoluteLocation _findOutsideLocation(TickProcessingContext context, Data data)
	{
		AbsoluteLocation outside = null;
		if (null != data.homeDoorLocation)
		{
			FacingDirection facing = context.previousBlockLookUp.readBlock(data.homeDoorLocation).getOrientation();
			outside = facing.getOutputBlockLocation(data.homeDoorLocation);
		}
		return outside;
	}


	// Note that the profession defaults to null, since it is late-bound based on the surroundings.
	// The inventory is just a map since it doesn't care about non-stackable properties, just the total number of items.
	public static record Data(TradingRegistry.Profession profession
		, Map<Item, Integer> inventory
		// Villagers can breed so we also use embed related data here.
		, CommonBreedingLogic.Data breeding
		// When entering love mode, the villager needs to eat and this is that accumulated food value (reduced when love
		// mode triggered).
		, int foodValueInStomach
		
		// Data below here is local ephemeral (not persisted to disk, nor sent over the network).
		// The item we want to purchase from our target villager.
		, Item itemToPurchase
		// True if the villager's last completed time-based navigation was going outside for the day (false meaning it was going inside for the night).
		, boolean hasHandledChangeToDay
		// The location of the villager's "home door" block.
		, AbsoluteLocation homeDoorLocation
	) {}

	public static class DataBuilder
	{
		public static DataBuilder existing(Data existing)
		{
			return new DataBuilder(existing.profession
				, existing.inventory
				, existing.breeding
				, existing.foodValueInStomach
				, existing.itemToPurchase
				, existing.hasHandledChangeToDay
				, existing.homeDoorLocation
			);
		}
		private TradingRegistry.Profession _profession;
		private Map<Item, Integer> _inventory;
		private CommonBreedingLogic.Data _breeding;
		private int _foodValueInStomach;
		private Item _itemToPurchase;
		private boolean _hasHandledChangeToDay;
		private AbsoluteLocation _homeDoorLocation;
	
		private DataBuilder(TradingRegistry.Profession profession
			, Map<Item, Integer> inventory
			, CommonBreedingLogic.Data breeding
			, int foodValueInStomach
			, Item itemToPurchase
			, boolean hasHandledChangeToDay
			, AbsoluteLocation homeDoorLocation
		)
		{
			_profession = profession;
			_inventory = inventory;
			_breeding = breeding;
			_foodValueInStomach = foodValueInStomach;
			_itemToPurchase = itemToPurchase;
			_hasHandledChangeToDay = hasHandledChangeToDay;
			_homeDoorLocation = homeDoorLocation;
		}
		public Data finish()
		{
			return new Data(_profession
				, _inventory
				, _breeding
				, _foodValueInStomach
				, _itemToPurchase
				, _hasHandledChangeToDay
				, _homeDoorLocation
			);
		}
		public DataBuilder profession(TradingRegistry.Profession profession)
		{
			_profession = profession;
			return this;
		}
		public DataBuilder inventory(Map<Item, Integer> inventory)
		{
			_inventory = Collections.unmodifiableMap(inventory);
			return this;
		}
		public DataBuilder breeding(CommonBreedingLogic.Data breeding)
		{
			_breeding = breeding;
			return this;
		}
		public DataBuilder foodValue(int foodValueInStomach)
		{
			_foodValueInStomach = foodValueInStomach;
			return this;
		}
		public DataBuilder purchase(Item itemToPurchase)
		{
			_itemToPurchase = itemToPurchase;
			return this;
		}
		public DataBuilder handledDay(boolean hasHandledChangeToDay)
		{
			_hasHandledChangeToDay = hasHandledChangeToDay;
			return this;
		}
		public DataBuilder homeDoor(AbsoluteLocation homeDoorLocation)
		{
			_homeDoorLocation = homeDoorLocation;;
			return this;
		}
	}
}
