package com.chestwaypoints.client;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ScrollableLayout;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** The menu the keybind opens: master switch, which blocks get waypoints, and the detection range. */
public class ChestWaypointsScreen extends Screen {
	private static final int BUTTON_WIDTH = 200;
	private static final int SMALL_BUTTON_WIDTH = 20;

	private HeaderAndFooterLayout layout;
	private Button minusButton;
	private Button rangeButton;
	private Button plusButton;

	public ChestWaypointsScreen() {
		super(Component.translatable("gui.chestwaypoints.title"));
	}

	@Override
	public void resize(int width, int height) {
		super.resize(width, height);
		this.rebuildWidgets();
	}

	@Override
	protected void init() {
		this.layout = new HeaderAndFooterLayout(this);
		this.addTitle();
		this.addContents();
		this.addFooter();
		this.layout.visitWidgets(this::addRenderableWidget);
		this.repositionElements();
	}

	private void addTitle() {
		LinearLayout header = LinearLayout.vertical().spacing(4);
		header.defaultCellSetting().alignHorizontallyCenter();
		header.addChild(new StringWidget(this.title, this.font));
		header.arrangeElements();
		this.layout.addToHeader(header);
	}

	private void addContents() {
		LinearLayout body = LinearLayout.vertical().spacing(4);
		body.defaultCellSetting().alignHorizontallyCenter();

		// Master on/off switch.
		Button enabledButton = Button.builder(enabledText(), (button) -> {
			ChestWaypointsConfig.setEnabled(!ChestWaypointsConfig.isEnabled());
			button.setMessage(enabledText());
		}).width(BUTTON_WIDTH).build();
		body.addChild(enabledButton);

		// One on/off button per kind of block.
		for (WaypointTarget target : WaypointTarget.values()) {
			Button targetButton = Button.builder(targetText(target), (button) -> {
				ChestWaypointsConfig.setTargetEnabled(target, !ChestWaypointsConfig.isTargetEnabled(target));
				button.setMessage(targetText(target));
			}).width(BUTTON_WIDTH).build();
			body.addChild(targetButton);
		}

		// Opens the entity picker (mobs, players, item frames, ...).
		Button entitiesButton = Button.builder(entitiesText(),
				(button) -> this.minecraft.gui.setScreen(new EntitySelectScreen(this))).width(BUTTON_WIDTH).build();
		body.addChild(entitiesButton);

		// Detection range: [-] [Detection range: N blocks] [+]
		LinearLayout rangeRow = LinearLayout.horizontal().spacing(5);
		rangeRow.defaultCellSetting().alignVerticallyMiddle();

		this.minusButton = Button.builder(Component.literal("-"), (button) -> this.changeRange(-ChestWaypointsConfig.RANGE_STEP))
				.width(SMALL_BUTTON_WIDTH).build();
		// The middle button only displays the value, so it is never clickable.
		this.rangeButton = Button.builder(rangeText(), (button) -> { })
				.width(BUTTON_WIDTH - 2 * (SMALL_BUTTON_WIDTH + 5)).build();
		this.rangeButton.active = false;
		this.plusButton = Button.builder(Component.literal("+"), (button) -> this.changeRange(ChestWaypointsConfig.RANGE_STEP))
				.width(SMALL_BUTTON_WIDTH).build();

		rangeRow.addChild(this.minusButton);
		rangeRow.addChild(this.rangeButton);
		rangeRow.addChild(this.plusButton);
		body.addChild(rangeRow);
		this.refreshRangeWidgets();

		// Scrolls if the window is too small to show everything.
		body.arrangeElements();
		ScrollableLayout scrollable = new ScrollableLayout(this.minecraft, body, this.layout.getContentHeight());
		body.arrangeElements();
		this.layout.addToContents(scrollable);
	}

	private void addFooter() {
		this.layout.addToFooter(Button.builder(CommonComponents.GUI_DONE, (button) -> this.onClose()).width(BUTTON_WIDTH).build());
	}

	protected void repositionElements() {
		this.layout.arrangeElements();
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(null);
	}

	private void changeRange(int delta) {
		ChestWaypointsConfig.setRange(ChestWaypointsConfig.getRange() + delta);
		this.refreshRangeWidgets();
	}

	private void refreshRangeWidgets() {
		int range = ChestWaypointsConfig.getRange();
		this.rangeButton.setMessage(rangeText());
		this.minusButton.active = range > ChestWaypointsConfig.MIN_RANGE;
		this.plusButton.active = range < ChestWaypointsConfig.MAX_RANGE;
	}

	private static Component onOff(boolean value) {
		return Component.translatable(value ? "options.on" : "options.off");
	}

	private static Component enabledText() {
		return Component.translatable("gui.chestwaypoints.option",
				Component.translatable("gui.chestwaypoints.enabled"), onOff(ChestWaypointsConfig.isEnabled()));
	}

	private static Component targetText(WaypointTarget target) {
		return Component.translatable("gui.chestwaypoints.option",
				Component.translatable(target.translationKey()), onOff(ChestWaypointsConfig.isTargetEnabled(target)));
	}

	private static Component entitiesText() {
		return Component.translatable("gui.chestwaypoints.entities", ChestWaypointsConfig.getEntityCount());
	}

	private static Component rangeText() {
		return Component.translatable("gui.chestwaypoints.range", ChestWaypointsConfig.getRange());
	}
}
