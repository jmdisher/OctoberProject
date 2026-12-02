package com.jeffdisher.october.actions;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import com.jeffdisher.october.aspects.AspectRegistry;
import com.jeffdisher.october.aspects.Environment;
import com.jeffdisher.october.aspects.FlagsAspect;
import com.jeffdisher.october.aspects.TradingRegistry;
import com.jeffdisher.october.creatures.CommonBreedingLogic;
import com.jeffdisher.october.creatures.DirectWithTarget;
import com.jeffdisher.october.creatures.ExtensionVillager;
import com.jeffdisher.october.creatures.NearToTarget;
import com.jeffdisher.october.creatures.PlanThroughDoor;
import com.jeffdisher.october.data.CuboidData;
import com.jeffdisher.october.logic.CommonChangeSink;
import com.jeffdisher.october.logic.EntityCollection;
import com.jeffdisher.october.logic.PropertyHelpers;
import com.jeffdisher.october.logic.ScheduledChange;
import com.jeffdisher.october.properties.PropertyRegistry;
import com.jeffdisher.october.subactions.EntitySubActionSendTrade;
import com.jeffdisher.october.types.AbsoluteLocation;
import com.jeffdisher.october.types.Block;
import com.jeffdisher.october.types.ContextBuilder;
import com.jeffdisher.october.types.CreatureEntity;
import com.jeffdisher.october.types.CuboidAddress;
import com.jeffdisher.october.types.Entity;
import com.jeffdisher.october.types.EntityLocation;
import com.jeffdisher.october.types.EntityType;
import com.jeffdisher.october.types.EventRecord;
import com.jeffdisher.october.types.FacingDirection;
import com.jeffdisher.october.types.IEntityAction;
import com.jeffdisher.october.types.Item;
import com.jeffdisher.october.types.ItemSlot;
import com.jeffdisher.october.types.Items;
import com.jeffdisher.october.types.MinimalEntity;
import com.jeffdisher.october.types.MutableCreature;
import com.jeffdisher.october.types.MutableEntity;
import com.jeffdisher.october.types.NonStackableItem;
import com.jeffdisher.october.types.TargetedAction;
import com.jeffdisher.october.types.TickProcessingContext;
import com.jeffdisher.october.utils.CuboidGenerator;


/**
 * A test suite related to actions associated with villager interactions.  These are handled in there own suite since
 * there are some complex mechanics associated with villagers which might as well be tested and managed together.
 */
public class TestVillagerActions
{
	private static Environment ENV;
	private static Item COIN;
	private static Item SAPLING;
	private static Item STONE_HATCHET;
	private static Item LOG;
	private static Item STICK;
	private static Item APPLE;
	private static EntityType VILLAGER;
	private static TradingRegistry.Profession FORESTER;
	private static TradingRegistry.Profession TOOL_SMITH;

	@BeforeClass
	public static void setup() throws Throwable
	{
		ENV = Environment.createSharedInstance();
		COIN = ENV.items.getItemById("op.coin");
		SAPLING = ENV.items.getItemById("op.sapling");
		STONE_HATCHET = ENV.items.getItemById("op.stone_hatchet");
		LOG = ENV.items.getItemById("op.log");
		STICK = ENV.items.getItemById("op.stick");
		APPLE = ENV.items.getItemById("op.apple");
		VILLAGER = ENV.creatures.getTypeById("op.villager");
		FORESTER = ENV.trading.getProfessionById("op.forester");
		TOOL_SMITH = ENV.trading.getProfessionById("op.tool_smith");
	}
	@AfterClass
	public static void tearDown()
	{
		Environment.clearSharedInstance();
	}

	@Test
	public void storeBuyResponseToVillager()
	{
		// Show that a villager's buy response will correctly update its inventory.
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(5.0f, 5.0f, 5.0f), 1000L));
		mutable.newExtendedData = _emptyData(FORESTER);
		
		// We show both the stackable and non-stackable examples.
		NonStackableItem hatchetItem = PropertyHelpers.newItemWithDefaults(ENV, STONE_HATCHET);
		Items saplingStack = new Items(SAPLING, 1);
		
		EntityActionStoreToCreatureInventory storeHatchet = new EntityActionStoreToCreatureInventory(ItemSlot.fromNonStack(hatchetItem));
		EntityActionStoreToCreatureInventory storeSapling = new EntityActionStoreToCreatureInventory(ItemSlot.fromStack(saplingStack));
		
		// We will also show the failed/refund case.
		Items refund = new Items(COIN, 20);
		EntityActionStoreToCreatureInventory refundCoins = new EntityActionStoreToCreatureInventory(ItemSlot.fromStack(refund));
		
		Assert.assertTrue(storeHatchet.applyChange(null, mutable));
		Assert.assertEquals(1, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().size());
		Assert.assertEquals(1, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(STONE_HATCHET).intValue());
		Assert.assertTrue(storeSapling.applyChange(null, mutable));
		Assert.assertEquals(2, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().size());
		Assert.assertEquals(1, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(SAPLING).intValue());
		Assert.assertTrue(refundCoins.applyChange(null, mutable));
		Assert.assertEquals(2, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().size());
		Assert.assertEquals(1, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(STONE_HATCHET).intValue());
		Assert.assertEquals(1, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(SAPLING).intValue());
	}

	@Test
	public void receiveTradeVillagerBuy()
	{
		// Show how the villager handles receiving a trade for one of its buy offers.
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(5.0f, 5.0f, 5.0f), 1000L));
		mutable.newExtendedData = _data(FORESTER, Map.of(STONE_HATCHET, 1));
		
		// Only players can fulfil the buy orders (villagers may satisfy their own buy orders by asking for another villager's sell orders).
		int playerId = 1;
		
		// We will make requests to fulfil its stackable and non-stackable buy orders.
		NonStackableItem nonStack = PropertyHelpers.newItemWithDefaults(ENV, STONE_HATCHET);
		EntityActionReceiveTrade hatchetOrder = new EntityActionReceiveTrade(ItemSlot.fromNonStack(nonStack), COIN, playerId);
		EntityActionReceiveTrade saplingOrder = new EntityActionReceiveTrade(ItemSlot.fromStack(new Items(SAPLING, 1)), COIN, playerId);
		
		// Run these and verify how the state changes and what responses we see.
		CommonChangeSink changes = new CommonChangeSink(Set.of(playerId), null, null);
		_SingleEventSink events = new _SingleEventSink();
		TickProcessingContext context = ContextBuilder.build()
			.sinks(null, changes)
			.eventSink(events)
			.finish()
		;
		Assert.assertTrue(hatchetOrder.applyChange(context, mutable));
		Assert.assertEquals(1, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().size());
		Assert.assertEquals(2, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(STONE_HATCHET).intValue());
		List<TargetedAction<ScheduledChange>> list = changes.takeExportedChanges();
		Assert.assertEquals(1, list.size());
		Assert.assertEquals("Store to entity inventory Items[type=Item[id=op.coin, name=Coin, number=119], count=20]", list.get(0).action().change().toString());
		Assert.assertEquals(new EventRecord(EventRecord.Type.TRADE_RECEIVED
			, EventRecord.Cause.NONE
			, mutable.getLocation().getBlockLocation()
			, mutable.getId()
			, playerId
		), events.record);
		
		changes = new CommonChangeSink(Set.of(playerId), null, null);
		events = new _SingleEventSink();
		context = ContextBuilder.build()
			.sinks(null, changes)
			.eventSink(events)
			.finish()
		;
		Assert.assertTrue(saplingOrder.applyChange(context, mutable));
		Assert.assertEquals(2, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().size());
		Assert.assertEquals(2, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(STONE_HATCHET).intValue());
		Assert.assertEquals(1, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(SAPLING).intValue());
		list = changes.takeExportedChanges();
		Assert.assertEquals(1, list.size());
		Assert.assertEquals("Store to entity inventory Items[type=Item[id=op.coin, name=Coin, number=119], count=1]", list.get(0).action().change().toString());
		Assert.assertEquals(new EventRecord(EventRecord.Type.TRADE_RECEIVED
			, EventRecord.Cause.NONE
			, mutable.getLocation().getBlockLocation()
			, mutable.getId()
			, playerId
		), events.record);
		
		// Run the hatchet order again to see that it fails since we are over limit.
		changes = new CommonChangeSink(Set.of(playerId), null, null);
		context = ContextBuilder.build().sinks(null, changes).finish();
		Assert.assertFalse(hatchetOrder.applyChange(context, mutable));
		Assert.assertEquals(2, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().size());
		Assert.assertEquals(2, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(STONE_HATCHET).intValue());
		Assert.assertEquals(1, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(SAPLING).intValue());
		list = changes.takeExportedChanges();
		Assert.assertEquals(1, list.size());
		Assert.assertEquals(String.format("Store to entity inventory %s", nonStack), list.get(0).action().change().toString());
	}

	@Test
	public void receiveTradeVillagerSellPlayer()
	{
		// Show how the villager handles receiving a trade for one of its sell offers from a player.
		// This requires that we have a forester and a tool maker, so we can test both stackable and non-stackable.
		MutableCreature forester = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(5.0f, 5.0f, 5.0f), 1000L));
		forester.newExtendedData = _data(FORESTER, Map.of(LOG, 1));
		MutableCreature toolSmith = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(5.0f, 5.0f, 5.0f), 1000L));
		toolSmith.newExtendedData = _data(TOOL_SMITH, Map.of(STONE_HATCHET, 2));
		
		int playerId = 1;
		
		// We will make requests to fulfil its stackable and non-stackable buy orders.
		EntityActionReceiveTrade logOrder = new EntityActionReceiveTrade(ItemSlot.fromStack(new Items(COIN, 4)), LOG, playerId);
		EntityActionReceiveTrade hatchetOrder = new EntityActionReceiveTrade(ItemSlot.fromStack(new Items(COIN, 7)), STONE_HATCHET, playerId);
		
		// Run these and verify how the state changes and what responses we see.
		CommonChangeSink changes = new CommonChangeSink(Set.of(playerId), null, null);
		_SingleEventSink events = new _SingleEventSink();
		TickProcessingContext context = ContextBuilder.build()
			.sinks(null, changes)
			.eventSink(events)
			.finish()
		;
		Assert.assertTrue(hatchetOrder.applyChange(context, toolSmith));
		Assert.assertEquals(1, ((ExtensionVillager.Data)toolSmith.newExtendedData).inventory().size());
		Assert.assertEquals(1, ((ExtensionVillager.Data)toolSmith.newExtendedData).inventory().get(STONE_HATCHET).intValue());
		List<TargetedAction<ScheduledChange>> list = changes.takeExportedChanges();
		Assert.assertEquals(1, list.size());
		Assert.assertTrue(list.get(0).action().change().toString().startsWith("Store to entity inventory NonStackableItem[type=Item[id=op.stone_hatchet,"));
		Assert.assertEquals(new EventRecord(EventRecord.Type.TRADE_RECEIVED
			, EventRecord.Cause.NONE
			, toolSmith.getLocation().getBlockLocation()
			, toolSmith.getId()
			, playerId
		), events.record);
		
		changes = new CommonChangeSink(Set.of(playerId), null, null);
		events = new _SingleEventSink();
		context = ContextBuilder.build()
			.sinks(null, changes)
			.eventSink(events)
			.finish()
		;
		Assert.assertTrue(logOrder.applyChange(context, forester));
		Assert.assertEquals(0, ((ExtensionVillager.Data)forester.newExtendedData).inventory().size());
		list = changes.takeExportedChanges();
		Assert.assertEquals(1, list.size());
		Assert.assertEquals("Store to entity inventory Items[type=Item[id=op.log, name=Log, number=2], count=1]", list.get(0).action().change().toString());
		Assert.assertEquals(new EventRecord(EventRecord.Type.TRADE_RECEIVED
			, EventRecord.Cause.NONE
			, toolSmith.getLocation().getBlockLocation()
			, toolSmith.getId()
			, playerId
		), events.record);
		
		// Run the log order again to see that it fails since they no longer have any.
		changes = new CommonChangeSink(Set.of(playerId), null, null);
		context = ContextBuilder.build().sinks(null, changes).finish();
		Assert.assertFalse(logOrder.applyChange(context, forester));
		Assert.assertEquals(0, ((ExtensionVillager.Data)forester.newExtendedData).inventory().size());
		list = changes.takeExportedChanges();
		Assert.assertEquals(1, list.size());
		Assert.assertEquals("Store to entity inventory Items[type=Item[id=op.coin, name=Coin, number=119], count=4]", list.get(0).action().change().toString());
	}

	@Test
	public void receiveTradeVillagerSellVillager()
	{
		// Show how the villager handles receiving a trade for one of its sell offers from another villager.
		// This requires that we have a forester and a tool maker, so we can test both stackable and non-stackable.
		MutableCreature forester = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(5.0f, 5.0f, 5.0f), 1000L));
		forester.newExtendedData = _data(FORESTER, Map.of(LOG, 1));
		MutableCreature toolSmith = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(5.0f, 5.0f, 5.0f), 1000L));
		toolSmith.newExtendedData = _data(TOOL_SMITH, Map.of(STONE_HATCHET, 2));
		
		int villagerId = -2;
		
		// We will make requests to fulfil its stackable and non-stackable buy orders.
		EntityActionReceiveTrade logOrder = new EntityActionReceiveTrade(ItemSlot.fromStack(new Items(COIN, 4)), LOG, villagerId);
		EntityActionReceiveTrade hatchetOrder = new EntityActionReceiveTrade(ItemSlot.fromStack(new Items(COIN, 7)), STONE_HATCHET, villagerId);
		
		// Run these and verify how the state changes and what responses we see.
		CommonChangeSink changes = new CommonChangeSink(null, Set.of(villagerId), null);
		_SingleEventSink events = new _SingleEventSink();
		TickProcessingContext context = ContextBuilder.build()
			.sinks(null, changes)
			.eventSink(events)
			.finish()
		;
		Assert.assertTrue(hatchetOrder.applyChange(context, toolSmith));
		Assert.assertEquals(1, ((ExtensionVillager.Data)toolSmith.newExtendedData).inventory().size());
		Assert.assertEquals(1, ((ExtensionVillager.Data)toolSmith.newExtendedData).inventory().get(STONE_HATCHET).intValue());
		List<TargetedAction<IEntityAction<MutableCreature>>> list = changes.takeExportedCreatureChanges();
		Assert.assertEquals(1, list.size());
		Assert.assertEquals("Store to creature inventory: Item[id=op.stone_hatchet, name=Stone Hatchet, number=63]", list.get(0).action().toString());
		Assert.assertEquals(new EventRecord(EventRecord.Type.TRADE_RECEIVED
			, EventRecord.Cause.NONE
			, toolSmith.getLocation().getBlockLocation()
			, toolSmith.getId()
			, villagerId
		), events.record);
		
		changes = new CommonChangeSink(null, Set.of(villagerId), null);
		events = new _SingleEventSink();
		context = ContextBuilder.build()
			.sinks(null, changes)
			.eventSink(events)
			.finish()
		;
		Assert.assertTrue(logOrder.applyChange(context, forester));
		Assert.assertEquals(0, ((ExtensionVillager.Data)forester.newExtendedData).inventory().size());
		list = changes.takeExportedCreatureChanges();
		Assert.assertEquals(1, list.size());
		Assert.assertEquals("Store to creature inventory: Item[id=op.log, name=Log, number=2](1)", list.get(0).action().toString());
		Assert.assertEquals(new EventRecord(EventRecord.Type.TRADE_RECEIVED
			, EventRecord.Cause.NONE
			, toolSmith.getLocation().getBlockLocation()
			, toolSmith.getId()
			, villagerId
		), events.record);
		
		// Run the log order again to see that it fails since they no longer have any.
		changes = new CommonChangeSink(null, Set.of(villagerId), null);
		context = ContextBuilder.build().sinks(null, changes).finish();
		Assert.assertFalse(logOrder.applyChange(context, forester));
		Assert.assertEquals(0, ((ExtensionVillager.Data)forester.newExtendedData).inventory().size());
		list = changes.takeExportedCreatureChanges();
		Assert.assertEquals(1, list.size());
		Assert.assertEquals("Store to creature inventory: Item[id=op.coin, name=Coin, number=119](4)", list.get(0).action().toString());
	}

	@Test
	public void extensionBuyHelpers()
	{
		// Show that the special helpers added for buy trades in ExtensionVillager work.
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(5.0f, 5.0f, 5.0f), 1000L));
		ExtensionVillager extension = (ExtensionVillager)mutable.getType().extension();
		ItemSlot hatchetToBuy = ItemSlot.fromNonStack(PropertyHelpers.newItemWithDefaults(ENV, STONE_HATCHET));
		
		// Show when the inventory is empty.
		mutable.newExtendedData = _emptyData(FORESTER);
		MinimalEntity emptyMinimal = MinimalEntity.fromCreature(mutable.freeze());
		Assert.assertTrue(EntitySubActionSendTrade.villagerTradeOffers(ENV, emptyMinimal).get(STONE_HATCHET) > 0);
		Assert.assertEquals(20, extension.coinsToReturnForVillagerBuyTrade(ENV, mutable, hatchetToBuy));
		Assert.assertEquals(1, ((ExtensionVillager.Data) mutable.newExtendedData).inventory().get(STONE_HATCHET).intValue());
		
		// Show when the inventory is full.
		mutable.newExtendedData = _data(FORESTER, Map.of(STONE_HATCHET, 2));
		MinimalEntity fullMinimal = MinimalEntity.fromCreature(mutable.freeze());
		Assert.assertNull(EntitySubActionSendTrade.villagerTradeOffers(ENV, fullMinimal).get(STONE_HATCHET));
		Assert.assertEquals(0, extension.coinsToReturnForVillagerBuyTrade(ENV, mutable, hatchetToBuy));
		Assert.assertEquals(2, ((ExtensionVillager.Data) mutable.newExtendedData).inventory().get(STONE_HATCHET).intValue());
	}

	@Test
	public void extensionSellHelpers()
	{
		// Show that the special helpers added for sell trades in ExtensionVillager work.
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(5.0f, 5.0f, 5.0f), 1000L));
		ExtensionVillager extension = (ExtensionVillager)mutable.getType().extension();
		
		// Show when the inventory has items.
		mutable.newExtendedData = _data(FORESTER, Map.of(LOG, 2));
		MinimalEntity itemMinimal = MinimalEntity.fromCreature(mutable.freeze());
		Assert.assertEquals(-4, EntitySubActionSendTrade.villagerTradeOffers(ENV, itemMinimal).get(LOG).intValue());
		Assert.assertEquals(ItemSlot.fromStack(new Items(LOG, 1)), extension.purchaseToReturnForVillagerSellTrade(ENV, mutable, LOG, 4));
		Assert.assertEquals(1, ((ExtensionVillager.Data) mutable.newExtendedData).inventory().get(LOG).intValue());
		
		// Show when the inventory is empty.
		mutable.newExtendedData = _emptyData(FORESTER);
		MinimalEntity emptyMinimal = MinimalEntity.fromCreature(mutable.freeze());
		Assert.assertNull(EntitySubActionSendTrade.villagerTradeOffers(ENV, emptyMinimal).get(LOG));
		Assert.assertEquals(null, extension.purchaseToReturnForVillagerSellTrade(ENV, mutable, LOG, 4));
	}

	@Test
	public void storeToInventory()
	{
		// Show that the special helper to store to an inventory works.
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(5.0f, 5.0f, 5.0f), 1000L));
		ExtensionVillager extension = (ExtensionVillager)mutable.getType().extension();
		
		mutable.newExtendedData = _emptyData(FORESTER);
		
		extension.storeItemsToVillagerInventory(ENV, mutable, STONE_HATCHET);
		Assert.assertEquals(1, ((ExtensionVillager.Data) mutable.newExtendedData).inventory().get(STONE_HATCHET).intValue());
		
		extension.storeItemsToVillagerInventory(ENV, mutable, STONE_HATCHET);
		Assert.assertEquals(2, ((ExtensionVillager.Data) mutable.newExtendedData).inventory().get(STONE_HATCHET).intValue());
		
		extension.storeItemsToVillagerInventory(ENV, mutable, SAPLING);
		Assert.assertEquals(2, ((ExtensionVillager.Data) mutable.newExtendedData).inventory().get(STONE_HATCHET).intValue());
		Assert.assertEquals(1, ((ExtensionVillager.Data) mutable.newExtendedData).inventory().get(SAPLING).intValue());
	}

	@Test
	public void craft()
	{
		// Show that we will craft a required object (we rely on CreatureLogic to impose any kind of common cooldown logic).
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(5.0f, 5.0f, 5.0f), 1000L));
		ExtensionVillager extension = (ExtensionVillager)mutable.getType().extension();
		
		mutable.nextActionMillis = 2L * ContextBuilder.DEFAULT_MILLIS_PER_TICK;
		mutable.newExtendedData = ExtensionVillager.DataBuilder.existing(extension.buildDefaultExtendedData(0L))
			.profession(FORESTER)
			.inventory(Map.of(STONE_HATCHET, 1
				, SAPLING, 5
			))
			.finish()
		;
		
		// This should fail when still on cooldown.
		_SingleEventSink events = new _SingleEventSink();
		TickProcessingContext context = ContextBuilder.build()
			.tick(1L)
			.eventSink(events)
			.finish()
		;
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(), Map.of(mutable.getId(), mutable.freeze()));
		Assert.assertTrue(extension.didTakeSpecialAction(mutable, context, entityCollection));
		Assert.assertEquals(0, ((ExtensionVillager.Data) mutable.newExtendedData).inventory().getOrDefault(STONE_HATCHET, 0).intValue());
		Assert.assertEquals(1, ((ExtensionVillager.Data) mutable.newExtendedData).inventory().get(SAPLING).intValue());
		Assert.assertEquals(4, ((ExtensionVillager.Data) mutable.newExtendedData).inventory().get(STICK).intValue());
		Assert.assertEquals(8, ((ExtensionVillager.Data) mutable.newExtendedData).inventory().get(LOG).intValue());
		Assert.assertEquals(1, ((ExtensionVillager.Data) mutable.newExtendedData).inventory().get(APPLE).intValue());
		Assert.assertEquals(new EventRecord(EventRecord.Type.CRAFT_IN_INVENTORY_COMPLETE
			, EventRecord.Cause.NONE
			, mutable.getLocation().getBlockLocation()
			, mutable.getId()
			, mutable.getId()
		), events.record);
	}

	@Test
	public void findPurchaseTarget()
	{
		// Show that a villager will find a nearby villager who is selling something they need, if they don't have any of a recipe's crafted outputs.
		MutableCreature toolMutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(7.0f, 7.0f, 5.0f), 1000L));
		toolMutable.newExtendedData = _data(TOOL_SMITH, Map.of(STONE_HATCHET, 1));
		
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-2, VILLAGER, new EntityLocation(5.0f, 5.0f, 5.0f), 1000L));
		mutable.newExtendedData = _data(FORESTER, Map.of(SAPLING, 5));
		
		// Show that the forester will enter this mode to purchase a tool when asked to find a target.
		ExtensionVillager extension = (ExtensionVillager) mutable.newType.extension();
		TickProcessingContext context = ContextBuilder.build()
			.tick(1L)
			.finish()
		;
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(), Map.of(-1, toolMutable.freeze(), -2, mutable.freeze()));
		
		EntityType.TargetEntity target = extension.findDeliberateTarget(mutable, context, entityCollection);
		Assert.assertEquals(toolMutable.getId(), target.optionalId());
		Assert.assertEquals(toolMutable.getLocation(), target.location());
		Assert.assertEquals(STONE_HATCHET, ((ExtensionVillager.Data)mutable.newExtendedData).itemToPurchase());
	}

	@Test
	public void sendBuyOrderWhenClose()
	{
		// Show that a villager targeting another will send the buy order for its goods when it is within range.
		MutableCreature toolMutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(6.0f, 6.0f, 5.0f), 1000L));
		toolMutable.newExtendedData = _data(TOOL_SMITH, Map.of(STONE_HATCHET, 1));
		
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-2, VILLAGER, new EntityLocation(5.5f, 5.5f, 5.0f), 1000L));
		mutable.movementPlan = new DirectWithTarget(toolMutable.getId(), toolMutable.newLocation);
		mutable.newExtendedData = ExtensionVillager.DataBuilder.existing((ExtensionVillager.Data)VILLAGER.extension().buildDefaultExtendedData(0L))
			.profession(FORESTER)
			.inventory(Map.of(SAPLING, 5))
			.purchase(STONE_HATCHET)
			.finish()
		;
		
		// We should see the action sent to the tool smith and the purchase plan disappear.
		ExtensionVillager extension = (ExtensionVillager) mutable.newType.extension();
		CommonChangeSink changeSink = new CommonChangeSink(Set.of(), Set.of(-1, -2), Set.of());
		TickProcessingContext context = ContextBuilder.build()
			.tick(1L)
			.sinks(null, changeSink)
			.finish()
		;
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(), Map.of(-1, toolMutable.freeze(), -2, mutable.freeze()));
		Assert.assertTrue(extension.didTakeSpecialAction(mutable, context, entityCollection));
		Assert.assertEquals(null, mutable.movementPlan);
		Assert.assertEquals(null, ((ExtensionVillager.Data)mutable.newExtendedData).itemToPurchase());
		
		List<TargetedAction<IEntityAction<MutableCreature>>> changes = changeSink.takeExportedCreatureChanges();
		Assert.assertEquals(1, changes.size());
		Assert.assertEquals("TargetedAction[targetId=-1, action=Villager receive trade Item[id=op.coin, name=Coin, number=119](7), requesting Item[id=op.stone_hatchet, name=Stone Hatchet, number=63]]", changes.get(0).toString());
	}

	@Test
	public void checkFinalBreedingSteps()
	{
		// Show that the final steps in the breeding operations work correctly with villagers, when the breeding state is set for the test.
		// Define 2 villagers in love mode.
		MutableCreature toolMutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(6.0f, 6.0f, 5.0f), 1000L));
		toolMutable.newExtendedData = ExtensionVillager.DataBuilder.existing((ExtensionVillager.Data)VILLAGER.extension().buildDefaultExtendedData(0L))
			.profession(TOOL_SMITH)
			.breeding(new CommonBreedingLogic.Data(true, null, 0L))
			.finish()
		;
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-2, VILLAGER, new EntityLocation(5.5f, 5.5f, 5.0f), 1000L));
		mutable.newExtendedData = ExtensionVillager.DataBuilder.existing((ExtensionVillager.Data)VILLAGER.extension().buildDefaultExtendedData(0L))
			.profession(FORESTER)
			.breeding(new CommonBreedingLogic.Data(true, null, 0L))
			.finish()
		;
		
		// Show that they both target each other.
		ExtensionVillager extension = (ExtensionVillager) mutable.newType.extension();
		TickProcessingContext context = ContextBuilder.build()
			.tick(1L)
			.finish()
		;
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(), Map.of(-1, toolMutable.freeze(), -2, mutable.freeze()));
		
		EntityType.TargetEntity toolTarget = extension.findDeliberateTarget(toolMutable, context, entityCollection);
		EntityType.TargetEntity foresterTarget = extension.findDeliberateTarget(mutable, context, entityCollection);
		Assert.assertEquals(mutable.getId(), toolTarget.optionalId());
		Assert.assertEquals(mutable.newLocation, toolTarget.location());
		Assert.assertEquals(toolMutable.getId(), foresterTarget.optionalId());
		Assert.assertEquals(toolMutable.newLocation, foresterTarget.location());
		
		// Normally, CreatureLogic creates the movement plan which we will rely on to determine our target so create that, now.
		toolMutable.movementPlan = new NearToTarget(mutable.getId(), mutable.newLocation);
		mutable.movementPlan = new NearToTarget(toolMutable.getId(), toolMutable.newLocation);
		
		// Show that the larger ID will impregnate the lesser.
		Map<Integer, MinimalEntity> map = Map.of(
			toolMutable.getId(), MinimalEntity.fromCreature(toolMutable.freeze())
			, mutable.getId(), MinimalEntity.fromCreature(mutable.freeze())
		);
		CommonChangeSink sink = new CommonChangeSink(null, map.keySet(), null);
		EntityLocation[] out_spawn = new EntityLocation[1];
		context = ContextBuilder.build()
			.tick(1L)
			.lookups(null, new TickProcessingContext.IEntitySearch() {
				@Override
				public MinimalEntity getById(int id)
				{
					return map.get(id);
				}
				@Override
				public int[] findEntityIdsInRegion(EntityLocation base, EntityLocation edge)
				{
					throw new AssertionError("Not in test");
				}
			}, null)
			.sinks(null, sink)
			.spawner((EntityType type, EntityLocation location) -> {
				Assert.assertNull(out_spawn[0]);
				Assert.assertEquals(ENV.creatures.getTypeById("op.villager_baby"), type);
				out_spawn[0] = location;
			})
			.finish()
		;
		Assert.assertTrue(extension.didTakeSpecialAction(toolMutable, context, entityCollection));
		Assert.assertFalse(extension.didTakeSpecialAction(mutable, context, entityCollection));
		List<TargetedAction<IEntityAction<MutableCreature>>> actions = sink.takeExportedCreatureChanges();
		Assert.assertEquals(1, actions.size());
		IEntityAction<MutableCreature> action = actions.get(0).action();
		Assert.assertEquals("Impregnate by sire at EntityLocation[x=6.0, y=6.0, z=5.0]", action.toString());
		
		// Apply the call to the other mutable and then verify that the spawn happens correctly on next special action.
		Assert.assertTrue(action.applyChange(context, mutable));
		Assert.assertFalse(extension.didTakeSpecialAction(toolMutable, context, entityCollection));
		Assert.assertTrue(extension.didTakeSpecialAction(mutable, context, entityCollection));
		Assert.assertEquals(new EntityLocation(5.75f, 5.75f, 5.0f), out_spawn[0]);
	}

	@Test
	public void checkEatingToBreed()
	{
		// Show that an entity will eat food in its inventory to enter love mode if not crowded.
		Item bread = ENV.items.getItemById("op.bread");
		MutableCreature noFoodMutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(6.0f, 6.0f, 5.0f), 1000L));
		noFoodMutable.newExtendedData = ExtensionVillager.DataBuilder.existing((ExtensionVillager.Data)VILLAGER.extension().buildDefaultExtendedData(0L))
			.profession(TOOL_SMITH)
			.breeding(new CommonBreedingLogic.Data(false, null, 0L))
			.finish()
		;
		MutableCreature someFoodMutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(5.0f, 6.0f, 5.0f), 1000L));
		someFoodMutable.newExtendedData = ExtensionVillager.DataBuilder.existing((ExtensionVillager.Data)VILLAGER.extension().buildDefaultExtendedData(0L))
			.profession(TOOL_SMITH)
			.inventory(Map.of(bread, 1
				, APPLE, 2
			))
			.breeding(new CommonBreedingLogic.Data(false, null, 0L))
			.finish()
		;
		MutableCreature muchFoodMutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(6.0f, 5.0f, 5.0f), 1000L));
		muchFoodMutable.newExtendedData = ExtensionVillager.DataBuilder.existing((ExtensionVillager.Data)VILLAGER.extension().buildDefaultExtendedData(0L))
			.profession(TOOL_SMITH)
			.inventory(Map.of(bread, 9
				, APPLE, 8
			))
			.breeding(new CommonBreedingLogic.Data(false, null, 0L))
			.finish()
		;
		
		ExtensionVillager extension = (ExtensionVillager) noFoodMutable.newType.extension();
		TickProcessingContext context = ContextBuilder.build()
			.tick(1L)
			.finish()
		;
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(), Map.of(-1, noFoodMutable.freeze()
			, -2, someFoodMutable.freeze()
			, -3, muchFoodMutable.freeze()
		));
		
		// Show how these will all handle the situation when considering breeding.
		Assert.assertFalse(extension.didTakeSpecialAction(noFoodMutable, context, entityCollection));
		Assert.assertTrue(extension.didTakeSpecialAction(someFoodMutable, context, entityCollection));
		Assert.assertTrue(extension.didTakeSpecialAction(muchFoodMutable, context, entityCollection));
		
		ExtensionVillager.Data noFood = (ExtensionVillager.Data)noFoodMutable.newExtendedData;
		Assert.assertEquals(0, noFood.inventory().size());
		Assert.assertEquals(0, noFood.foodValueInStomach());
		Assert.assertFalse(noFood.breeding().inLoveMode());
		ExtensionVillager.Data someFood = (ExtensionVillager.Data)someFoodMutable.newExtendedData;
		Assert.assertEquals(0, someFood.inventory().size());
		Assert.assertEquals(40, someFood.foodValueInStomach());
		Assert.assertFalse(someFood.breeding().inLoveMode());
		ExtensionVillager.Data muchFood = (ExtensionVillager.Data)muchFoodMutable.newExtendedData;
		Assert.assertEquals(1, muchFood.inventory().size());
		Assert.assertEquals(0, muchFood.foodValueInStomach());
		Assert.assertTrue(muchFood.breeding().inLoveMode());
	}

	@Test
	public void noBreedingIfCrowded()
	{
		// Show that an entity will not begin to eat anything in its inventory if there are too many villagers and babies around them.
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(5.0f, 6.0f, 5.0f), 1000L));
		mutable.newExtendedData = ExtensionVillager.DataBuilder.existing((ExtensionVillager.Data)VILLAGER.extension().buildDefaultExtendedData(0L))
			.profession(TOOL_SMITH)
			.inventory(Map.of(APPLE, 2
			))
			.breeding(new CommonBreedingLogic.Data(false, null, 0L))
			.foodValue(10)
			.finish()
		;
		EntityType babyType = ENV.creatures.getTypeById("op.villager_baby");
		CreatureEntity baby = CreatureEntity.create(-1, babyType, new EntityLocation(6.0f, 6.0f, 5.0f), 1000L);
		
		ExtensionVillager extension = (ExtensionVillager) mutable.newType.extension();
		TickProcessingContext context = ContextBuilder.build()
			.tick(1L)
			.finish()
		;
		// (note that we will just cheat the entity collection with redundant entries since it only counds)
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(), Map.of(-1, mutable.freeze()
			, -2, mutable.freeze()
			, -3, mutable.freeze()
			, -4, baby
			, -5, baby
			, -6, mutable.freeze()
			, -7, mutable.freeze()
			, -8, baby
			, -9, baby
			, -10, mutable.freeze()
		));
		
		Assert.assertFalse(extension.didTakeSpecialAction(mutable, context, entityCollection));
		
		ExtensionVillager.Data data = (ExtensionVillager.Data)mutable.newExtendedData;
		Assert.assertEquals(1, data.inventory().size());
		Assert.assertEquals(10, data.foodValueInStomach());
		Assert.assertFalse(data.breeding().inLoveMode());
	}

	@Test
	public void decayWhenNotBusy()
	{
		// Show that a villager will decay one of its crafting outputs, if high enough in quantity, and if they have nothing else to do.
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(5.0f, 5.0f, 5.0f), 1000L));
		mutable.newExtendedData = _data(FORESTER, Map.of(LOG, 10, STICK, 4, SAPLING, 8));
		
		// We should decay the log until it reaches our output level, but never touch the stick or sapling.
		ExtensionVillager extension = (ExtensionVillager) mutable.newType.extension();
		TickProcessingContext context = ContextBuilder.build()
			.tick(1L)
			.finish()
		;
		EntityCollection entityCollection = EntityCollection.emptyCollection();
		
		Assert.assertTrue(extension.didTakeSpecialAction(mutable, context, entityCollection));
		Assert.assertEquals(9, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(LOG).intValue());
		Assert.assertEquals(4, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(STICK).intValue());
		Assert.assertEquals(8, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(SAPLING).intValue());
		
		Assert.assertTrue(extension.didTakeSpecialAction(mutable, context, entityCollection));
		Assert.assertEquals(8, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(LOG).intValue());
		Assert.assertEquals(4, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(STICK).intValue());
		Assert.assertEquals(8, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(SAPLING).intValue());
		
		Assert.assertFalse(extension.didTakeSpecialAction(mutable, context, entityCollection));
		Assert.assertEquals(8, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(LOG).intValue());
		Assert.assertEquals(4, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(STICK).intValue());
		Assert.assertEquals(8, ((ExtensionVillager.Data)mutable.newExtendedData).inventory().get(SAPLING).intValue());
	}

	@Test
	public void villagerTradeOffers()
	{
		// Show the combined trade offer mapping helper with different starting inventories.
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(5.0f, 5.0f, 5.0f), 1000L));
		mutable.newExtendedData = _data(FORESTER, FORESTER.targetInventory());
		CreatureEntity full = mutable.freeze();
		mutable.newExtendedData = _emptyData(FORESTER);
		CreatureEntity empty = mutable.freeze();
		
		// Full, we should only see the villager wanting to sell.
		Map<Item, Integer> fullOffers = EntitySubActionSendTrade.villagerTradeOffers(ENV, MinimalEntity.fromCreature(full));
		Assert.assertEquals(FORESTER.sellOffers().size(), fullOffers.size());
		for (Integer cost : fullOffers.values())
		{
			Assert.assertTrue(cost < 0);
		}
		
		// Empty, we should only see the villager wanting to buy.
		Map<Item, Integer> emptyOffers = EntitySubActionSendTrade.villagerTradeOffers(ENV, MinimalEntity.fromCreature(empty));
		Assert.assertEquals(FORESTER.buyOffers().size(), emptyOffers.size());
		for (Integer cost : emptyOffers.values())
		{
			Assert.assertTrue(cost > 0);
		}
	}

	@Test
	public void inventorySearch()
	{
		// Walk an entity inventory for items associated with a trade (since the local key is required and that can be a little tricky).
		Item sword = ENV.items.getItemById("op.iron_swird");
		int maxDurability = ENV.durability.getDurability(STONE_HATCHET);
		NonStackableItem damaged = new NonStackableItem(STONE_HATCHET, Map.of(PropertyRegistry.DURABILITY, maxDurability - 1
		));
		NonStackableItem named = new NonStackableItem(STONE_HATCHET, Map.of(PropertyRegistry.DURABILITY, maxDurability
			, PropertyRegistry.NAME, "Custom"
		));
		NonStackableItem valid1 = new NonStackableItem(STONE_HATCHET, Map.of(PropertyRegistry.DURABILITY, maxDurability
		));
		NonStackableItem valid2 = new NonStackableItem(STONE_HATCHET, Map.of(PropertyRegistry.DURABILITY, maxDurability
		));
		MutableEntity mutable = MutableEntity.createForTest(1);
		mutable.newInventory.addAllItems(LOG, 4);
		mutable.newInventory.addNonStackableAllowingOverflow(damaged);
		mutable.newInventory.addNonStackableAllowingOverflow(named);
		mutable.newInventory.addNonStackableAllowingOverflow(valid1);
		mutable.newInventory.addNonStackableAllowingOverflow(valid2);
		Entity player = mutable.freeze();
		
		Assert.assertEquals(1, EntitySubActionSendTrade.findKeyOfAcceptableLocalItemToTrade(ENV, player, LOG));
		Assert.assertEquals(0, EntitySubActionSendTrade.findKeyOfAcceptableLocalItemToTrade(ENV, player, APPLE));
		Assert.assertEquals(4, EntitySubActionSendTrade.findKeyOfAcceptableLocalItemToTrade(ENV, player, STONE_HATCHET));
		Assert.assertEquals(0, EntitySubActionSendTrade.findKeyOfAcceptableLocalItemToTrade(ENV, player, sword));
	}

	@Test
	public void findDoor()
	{
		// Shows that the villager will find a door as its target, when day breaks.
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(6.0f, 6.0f, 1.0f), 1000L));
		mutable.newExtendedData = ExtensionVillager.DataBuilder.existing((ExtensionVillager.Data)VILLAGER.extension().buildDefaultExtendedData(0L))
			.profession(TOOL_SMITH)
			.finish()
		;
		
		Block stone = ENV.blocks.fromItem(ENV.items.getItemById("op.stone"));
		Block door = ENV.blocks.fromItem(ENV.items.getItemById("op.door"));
		AbsoluteLocation doorLocation = new AbsoluteLocation(1, 10, 1);
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR);
		CuboidGenerator.fillPlane(cuboid, (byte)0, stone);
		cuboid.setData15(AspectRegistry.BLOCK, doorLocation.getBlockAddress(), door.item().number());
		cuboid.setData7(AspectRegistry.ORIENTATION, doorLocation.getBlockAddress(), FacingDirection.directionToByte(FacingDirection.WEST));
		
		long dayTick = 3000L;
		TickProcessingContext context = ContextBuilder.build()
			.tick(dayTick)
			.lookups(ContextBuilder.buildFunctionFetcher((CuboidAddress address) -> {
				return address.equals(cuboid.getCuboidAddress())
					? cuboid
					: null
				;
			}), null, null)
			.finish()
		;
		EntityCollection entityCollection = EntityCollection.fromMaps(Map.of(), Map.of(-1, mutable.freeze()));
		
		EntityType.TargetEntity dayTarget = VILLAGER.extension().findDeliberateTarget(mutable, context, entityCollection);
		Assert.assertEquals(CreatureEntity.NO_TARGET_ENTITY_ID, dayTarget.optionalId());
		Assert.assertEquals(doorLocation.getRelative(1, 0, 0).toEntityLocation(), dayTarget.location());
		ExtensionVillager.Data data = (ExtensionVillager.Data) mutable.newExtendedData;
		Assert.assertFalse(data.hasHandledChangeToDay());
		Assert.assertEquals(doorLocation, data.homeDoorLocation());
		
		// Now, show the change to night has no effect since we didn't yet move to the location.
		long nightTick = 9000L;
		context = ContextBuilder.build()
			.tick(nightTick)
			.lookups(ContextBuilder.buildFunctionFetcher((CuboidAddress address) -> {
				return address.equals(cuboid.getCuboidAddress())
					? cuboid
					: null
				;
			}), null, null)
			.finish()
		;
		EntityType.TargetEntity nightTarget = VILLAGER.extension().findDeliberateTarget(mutable, context, entityCollection);
		Assert.assertNull(nightTarget);
		
		// But does work if we set them to having handled the day mode (so they think it just became night).
		mutable.newExtendedData = ExtensionVillager.DataBuilder.existing((ExtensionVillager.Data)mutable.newExtendedData).handledDay(true).finish();
		nightTarget = VILLAGER.extension().findDeliberateTarget(mutable, context, entityCollection);
		Assert.assertEquals(CreatureEntity.NO_TARGET_ENTITY_ID, nightTarget.optionalId());
		Assert.assertEquals(doorLocation.getRelative(-1, 0, 0).toEntityLocation(), nightTarget.location());
		data = (ExtensionVillager.Data) mutable.newExtendedData;
		Assert.assertTrue(data.hasHandledChangeToDay());
		Assert.assertEquals(doorLocation, data.homeDoorLocation());
		
		// Move them to this target location to show that this would trigger the chain.
		mutable.newLocation = nightTarget.location();
		CreatureEntity.IMovementPlan chained = VILLAGER.extension().chainMovementPlan(context, mutable);
		Assert.assertNotNull(chained);
		
		// Move them to the other side of the door and shoe that this clears the movement plan and won't chain.
		mutable.movementPlan = chained;
		mutable.newLocation = dayTarget.location();
		mutable.movementPlan.updateMovementPlan(context, entityCollection, mutable);
		Assert.assertTrue(null == mutable.movementPlan);
		mutable.movementPlan = VILLAGER.extension().chainMovementPlan(context, mutable);
		Assert.assertTrue(null == mutable.movementPlan);
		
		// (note that this clears the flag that we handled the day so we will stay indoors).
		EntityType.TargetEntity noTarget = VILLAGER.extension().findDeliberateTarget(mutable, context, entityCollection);
		Assert.assertNull(noTarget);
		data = (ExtensionVillager.Data) mutable.newExtendedData;
		Assert.assertFalse(data.hasHandledChangeToDay());
		Assert.assertEquals(doorLocation, data.homeDoorLocation());
		
		// Since they handled the night, they will select a new target for day.
		context = ContextBuilder.build()
			.tick(dayTick)
			.lookups(ContextBuilder.buildFunctionFetcher((CuboidAddress address) -> {
				return address.equals(cuboid.getCuboidAddress())
					? cuboid
					: null
				;
			}), null, null)
			.finish()
		;
		dayTarget = VILLAGER.extension().findDeliberateTarget(mutable, context, entityCollection);
		Assert.assertEquals(CreatureEntity.NO_TARGET_ENTITY_ID, dayTarget.optionalId());
		Assert.assertEquals(doorLocation.getRelative(1, 0, 0).toEntityLocation(), dayTarget.location());
		data = (ExtensionVillager.Data) mutable.newExtendedData;
		Assert.assertFalse(data.hasHandledChangeToDay());
		Assert.assertEquals(doorLocation, data.homeDoorLocation());
	}

	@Test
	public void basicPlanThroughDoor()
	{
		// Show the basic functionality of PlanThroughDoor, as that is a complex component of villager activity.
		Block stone = ENV.blocks.fromItem(ENV.items.getItemById("op.stone"));
		Block door = ENV.blocks.fromItem(ENV.items.getItemById("op.door"));
		AbsoluteLocation doorLocation = new AbsoluteLocation(10, 10, 1);
		CuboidData cuboid = CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR);
		CuboidGenerator.fillPlane(cuboid, (byte)0, stone);
		cuboid.setData15(AspectRegistry.BLOCK, doorLocation.getBlockAddress(), door.item().number());
		TickProcessingContext context = _contextForCuboid(cuboid);
		
		// Show how we start by trying to open the door.
		MutableCreature mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(10.0f, 11.0f, 1.0f), 1000L));
		mutable.movementPlan = new PlanThroughDoor(new EntityLocation(10.0f, 9.0f, 1.0f), doorLocation, door);
		CreatureEntity.IMovementPlan original = mutable.movementPlan;
		mutable.movementPlan.updateMovementPlan(context, null, mutable);
		Assert.assertTrue(mutable.movementPlan == original);
		EntityActionSimpleMove<MutableCreature> action = mutable.movementPlan.planNextAction(context, mutable, context.millisPerTick);
		Assert.assertEquals("SimpleMove(STANDING), by 0.00, 0.00, Sub: Set logic state of AbsoluteLocation[x=10, y=10, z=1] to HIGH", action.toString());
		
		// Show what happens when the door is open.
		cuboid.setData7(AspectRegistry.FLAGS, doorLocation.getBlockAddress(), FlagsAspect.FLAG_ACTIVE);
		context = _contextForCuboid(cuboid);
		mutable.movementPlan.updateMovementPlan(context, null, mutable);
		Assert.assertTrue(mutable.movementPlan == original);
		action = mutable.movementPlan.planNextAction(context, mutable, context.millisPerTick);
		Assert.assertEquals("SimpleMove(WALKING), by 0.00, -0.20, Sub: null", action.toString());
		
		// Show what happens when we move them to their destination but the door is still open.
		mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(10.0f, 9.0f, 1.0f), 1000L));
		mutable.movementPlan = original;
		mutable.movementPlan.updateMovementPlan(context, null, mutable);
		Assert.assertTrue(mutable.movementPlan == original);
		action = mutable.movementPlan.planNextAction(context, mutable, context.millisPerTick);
		Assert.assertEquals("SimpleMove(STANDING), by 0.00, 0.00, Sub: Set logic state of AbsoluteLocation[x=10, y=10, z=1] to LOW", action.toString());
		
		// Close the door and show that this is done.
		cuboid.setData7(AspectRegistry.FLAGS, doorLocation.getBlockAddress(), (byte)0x0);
		context = _contextForCuboid(cuboid);
		mutable.movementPlan.updateMovementPlan(context, null, mutable);
		Assert.assertNull(mutable.movementPlan);
		
		// Failure case - Out of range.
		context = _contextForCuboid(cuboid);
		mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(10.0f, 15.0f, 1.0f), 1000L));
		mutable.movementPlan = original;
		mutable.movementPlan.updateMovementPlan(context, null, mutable);
		Assert.assertNull(mutable.movementPlan);
		
		// Failure case - destination is a block.
		cuboid.setData15(AspectRegistry.BLOCK, new AbsoluteLocation(10, 9, 1).getBlockAddress(), stone.item().number());
		context = _contextForCuboid(cuboid);
		mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(10.0f, 11.0f, 1.0f), 1000L));
		mutable.movementPlan = original;
		mutable.movementPlan.updateMovementPlan(context, null, mutable);
		Assert.assertNull(mutable.movementPlan);
		
		// Failure case - not loaded.
		context = _contextForCuboid(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(1, 1, 1), ENV.special.AIR));
		mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(10.0f, 11.0f, 1.0f), 1000L));
		mutable.movementPlan = original;
		mutable.movementPlan.updateMovementPlan(context, null, mutable);
		Assert.assertNull(mutable.movementPlan);
		
		// Failure case - Not a door.
		context = _contextForCuboid(CuboidGenerator.createFilledCuboid(CuboidAddress.fromInt(0, 0, 0), ENV.special.AIR));
		mutable = MutableCreature.existing(CreatureEntity.create(-1, VILLAGER, new EntityLocation(10.0f, 11.0f, 1.0f), 1000L));
		mutable.movementPlan = original;
		mutable.movementPlan.updateMovementPlan(context, null, mutable);
		Assert.assertNull(mutable.movementPlan);
	}


	private static ExtensionVillager.Data _emptyData(TradingRegistry.Profession profession)
	{
		return ExtensionVillager.DataBuilder.existing((ExtensionVillager.Data)VILLAGER.extension().buildDefaultExtendedData(0L))
			.profession(profession)
			.finish()
		;
	}

	private static ExtensionVillager.Data _data(TradingRegistry.Profession profession, Map<Item, Integer> inventory)
	{
		return ExtensionVillager.DataBuilder.existing((ExtensionVillager.Data)VILLAGER.extension().buildDefaultExtendedData(0L))
			.profession(profession)
			.inventory(inventory)
			.finish()
		;
	}

	private static TickProcessingContext _contextForCuboid(CuboidData cuboid)
	{
		TickProcessingContext context = ContextBuilder.build()
			.lookups(ContextBuilder.buildFunctionFetcher((CuboidAddress address) -> {
				return address.equals(cuboid.getCuboidAddress())
					? cuboid
					: null
				;
			}), null, null)
			.finish()
		;
		return context;
	}


	private static class _SingleEventSink implements TickProcessingContext.IEventSink
	{
		public EventRecord record;
		@Override
		public void post(EventRecord event)
		{
			Assert.assertNull(this.record);
			this.record = event;
		}
	}
}
