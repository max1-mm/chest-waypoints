package com.chestwaypoints.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ScrollableLayout;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Pick which entities (mobs, players, item frames, ...) get a waypoint. Has a search box and pages. */
public class EntitySelectScreen extends Screen {
	private static final int COLUMNS = 2;
	private static final int ROWS = 5;
	private static final int PAGE_SIZE = COLUMNS * ROWS;
	private static final int BUTTON_WIDTH = 150;
	private static final int GAP = 4;
	private static final int ARROW_WIDTH = 20;

	private record Entry(Identifier id, String name, String searchText) { }

	private final Screen parent;
	private final List<Entry> allEntries;
	private List<Entry> filtered;
	private String search = "";
	private int page = 0;

	private HeaderAndFooterLayout layout;
	private EditBox searchBox;
	private final Button[] slots = new Button[PAGE_SIZE];
	private Button prevButton;
	private Button pageButton;
	private Button nextButton;

	public EntitySelectScreen(Screen parent) {
		super(Component.translatable("gui.chestwaypoints.entities.title"));
		this.parent = parent;

		List<Entry> list = new ArrayList<>();

		for (Identifier id : BuiltInRegistries.ENTITY_TYPE.keySet()) {
			String name = EntityNames.displayName(id);
			list.add(new Entry(id, name, (name + " " + id).toLowerCase(Locale.ROOT)));
		}

		list.sort(Comparator.comparing((Entry entry) -> entry.name().toLowerCase(Locale.ROOT)));
		this.allEntries = List.copyOf(list);
		this.filtered = this.allEntries;
	}

	@Override
	public void resize(int width, int height) {
		super.resize(width, height);
		this.rebuildWidgets();
	}

	@Override
	protected void init() {
		this.filtered = filter(this.search);
		this.page = Math.min(this.page, this.lastPage());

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

		this.searchBox = new EditBox(this.font, 0, 0, 2 * BUTTON_WIDTH + GAP, 20,
				Component.translatable("gui.chestwaypoints.search"));
		this.searchBox.setValue(this.search); // set before the responder so it doesn't fire
		this.searchBox.setResponder(this::onSearchChanged);
		header.addChild(this.searchBox);

		header.arrangeElements();
		this.layout.setHeaderHeight(header.getHeight() + 6);
		this.layout.addToHeader(header);
	}

	private void addContents() {
		LinearLayout body = LinearLayout.vertical().spacing(GAP);
		body.defaultCellSetting().alignHorizontallyCenter();

		for (int row = 0; row < ROWS; row++) {
			LinearLayout rowLayout = LinearLayout.horizontal().spacing(GAP);

			for (int col = 0; col < COLUMNS; col++) {
				int slot = row * COLUMNS + col;
				Button button = Button.builder(Component.literal(""), (b) -> this.toggleSlot(slot))
						.width(BUTTON_WIDTH).build();
				this.slots[slot] = button;
				rowLayout.addChild(button);
			}

			body.addChild(rowLayout);
		}

		LinearLayout pager = LinearLayout.horizontal().spacing(GAP);
		this.prevButton = Button.builder(Component.literal("<"), (b) -> this.changePage(-1))
				.width(ARROW_WIDTH).build();
		// The middle button only displays "Page x / y", so it is never clickable.
		this.pageButton = Button.builder(Component.literal(""), (b) -> { })
				.width(COLUMNS * BUTTON_WIDTH + GAP - 2 * (ARROW_WIDTH + GAP)).build();
		this.pageButton.active = false;
		this.nextButton = Button.builder(Component.literal(">"), (b) -> this.changePage(1))
				.width(ARROW_WIDTH).build();
		pager.addChild(this.prevButton);
		pager.addChild(this.pageButton);
		pager.addChild(this.nextButton);
		body.addChild(pager);

		this.refreshButtons();

		// Scrolls if the window is too small to show everything.
		body.arrangeElements();
		ScrollableLayout scrollable = new ScrollableLayout(this.minecraft, body, this.layout.getContentHeight());
		body.arrangeElements();
		this.layout.addToContents(scrollable);
	}

	private void addFooter() {
		this.layout.addToFooter(Button.builder(CommonComponents.GUI_DONE, (button) -> this.onClose())
				.width(200).build());
	}

	protected void repositionElements() {
		this.layout.arrangeElements();
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(this.parent);
	}

	// ----------------------------------------------------------------- behaviour

	private List<Entry> filter(String text) {
		String needle = text.trim().toLowerCase(Locale.ROOT);

		if (needle.isEmpty()) {
			return this.allEntries;
		}

		List<Entry> result = new ArrayList<>();

		for (Entry entry : this.allEntries) {
			if (entry.searchText().contains(needle)) {
				result.add(entry);
			}
		}

		return result;
	}

	private void onSearchChanged(String text) {
		this.search = text;
		this.filtered = filter(text);
		this.page = 0;
		this.refreshButtons();
	}

	private int lastPage() {
		return Math.max(0, (this.filtered.size() - 1) / PAGE_SIZE);
	}

	private void changePage(int delta) {
		this.page = Math.max(0, Math.min(this.lastPage(), this.page + delta));
		this.refreshButtons();
	}

	private void toggleSlot(int slot) {
		int index = this.page * PAGE_SIZE + slot;

		if (index >= this.filtered.size()) {
			return;
		}

		Entry entry = this.filtered.get(index);
		ChestWaypointsConfig.setEntityEnabled(entry.id(), !ChestWaypointsConfig.isEntityEnabled(entry.id()));
		this.slots[slot].setMessage(entryText(entry));
	}

	private void refreshButtons() {
		for (int slot = 0; slot < PAGE_SIZE; slot++) {
			int index = this.page * PAGE_SIZE + slot;
			Button button = this.slots[slot];

			if (index < this.filtered.size()) {
				button.visible = true;
				button.setMessage(entryText(this.filtered.get(index)));
			} else {
				button.visible = false;
			}
		}

		this.pageButton.setMessage(Component.translatable("gui.chestwaypoints.page",
				this.page + 1, this.lastPage() + 1, this.filtered.size()));
		this.prevButton.active = this.page > 0;
		this.nextButton.active = this.page < this.lastPage();
	}

	private static Component entryText(Entry entry) {
		Component state = Component.translatable(ChestWaypointsConfig.isEntityEnabled(entry.id()) ? "options.on" : "options.off");
		return Component.translatable("gui.chestwaypoints.option", Component.literal(entry.name()), state);
	}
}
