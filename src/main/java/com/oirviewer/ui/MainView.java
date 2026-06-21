package com.oirviewer.ui;

import com.oirviewer.model.BinaryBlock;
import com.oirviewer.model.ImageBlock;
import com.oirviewer.model.OirFile;
import com.oirviewer.model.RawImageBlock;
import com.oirviewer.model.XmlBlock;
import com.oirviewer.parser.OirParser;
import com.oirviewer.parser.ParseException;
import com.oirviewer.parser.RawChannelImageExtractor;
import com.oirviewer.service.AppLogger;
import com.oirviewer.service.OirExportService;
import com.oirviewer.service.XmlMetadataService;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToolBar;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public class MainView {
    private final Stage stage;
    private final AppLogger logger;
    private final OirParser parser = new OirParser();
    private final XmlMetadataService xmlService = new XmlMetadataService();
    private final OirExportService exportService = new OirExportService(xmlService);
    private final BorderPane root = new BorderPane();

    private final Label statusLabel = new Label("Open an Olympus .oir file to begin.");
    private final ComboBox<XmlBlock> xmlBlockCombo = new ComboBox<>();
    private final TreeView<XmlNodeRef> xmlTree = new TreeView<>();
    private final TextArea selectedValueArea = new TextArea();
    private final TextField newTagNameField = new TextField();
    private final TextField newTagValueField = new TextField();
    private final TextField searchField = new TextField();
    private final TextArea readableMetadata = new TextArea();
    private final TextArea frameChannelSummary = new TextArea();
    private final ListView<ChannelGroup> channelList = new ListView<>();
    private final TextArea channelDetails = new TextArea();
    private final ListView<ImageBlock> channelImageList = new ListView<>();
    private final ImageView channelImageView = new ImageView();
    private final TableView<BinaryBlock> sectionsTable = new TableView<>();
    private final ListView<ImageBlock> imageList = new ListView<>();
    private final ImageView imageView = new ImageView();
    private final TextArea logArea = new TextArea();
    private final ProgressIndicator progress = new ProgressIndicator();
    private final Label xsdLabel = new Label("No XSD loaded");
    private final Label selectedNodeLabel = new Label("No XML node selected");

    private OirFile currentFile;
    private Path currentXsdPath;
    private boolean manualXsdLoaded;
    private final Map<XmlBlock, Path> generatedXsdPaths = new IdentityHashMap<>();
    private final List<TreeItem<XmlNodeRef>> searchMatches = new ArrayList<>();
    private int searchIndex = -1;

    public MainView(Stage stage, AppLogger logger) {
        this.stage = stage;
        this.logger = logger;
        this.logger.addListener(line -> Platform.runLater(() -> logArea.appendText(line + System.lineSeparator())));
        configureRoot();
    }

    public Parent getRoot() {
        return root;
    }

    private void configureRoot() {
        progress.setVisible(false);
        progress.setMaxSize(24, 24);
        root.setTop(buildToolbar());
        root.setCenter(buildContent());
        root.setBottom(buildStatusBar());
        configureTables();
        configureImageViewer();
        configureChannelViewer();
        configureXmlSelection();
    }

    private ToolBar buildToolbar() {
        Button openButton = new Button("Open OIR");
        openButton.setOnAction(event -> openOir());

        Button loadXsdButton = new Button("Load XSD");
        loadXsdButton.setOnAction(event -> loadXsd());

        Button validateButton = new Button("Validate XML");
        validateButton.setOnAction(event -> validateCurrentXml());

        Button exportButton = new Button("Export Modified OIR");
        exportButton.setOnAction(event -> exportModifiedOir());

        searchField.setPromptText("Search XML tags or values");
        searchField.setMinWidth(240);
        searchField.setOnAction(event -> selectNextSearchMatch());
        Button searchButton = new Button("Find Next");
        searchButton.setOnAction(event -> selectNextSearchMatch());

        return new ToolBar(openButton, loadXsdButton, validateButton, exportButton,
                new Label("  "), searchField, searchButton, progress);
    }

    private Parent buildContent() {
        SplitPane mainSplit = new SplitPane();
        mainSplit.setOrientation(Orientation.HORIZONTAL);
        mainSplit.getItems().addAll(buildXmlPanel(), buildTabs());
        mainSplit.setDividerPositions(0.36);
        return mainSplit;
    }

    private Parent buildXmlPanel() {
        xmlTree.setShowRoot(false);
        selectedValueArea.setPrefRowCount(4);
        selectedValueArea.setWrapText(true);
        newTagNameField.setPromptText("New tag name");
        newTagValueField.setPromptText("New tag value");

        Button applyValueButton = new Button("Apply Value");
        applyValueButton.setOnAction(event -> applySelectedValue());
        Button addTagButton = new Button("Add Tag");
        addTagButton.setOnAction(event -> addTagToSelectedElement());
        Button removeTagButton = new Button("Remove Selected Tag");
        removeTagButton.setOnAction(event -> removeSelectedTag());

        GridPane editor = new GridPane();
        editor.setHgap(8);
        editor.setVgap(8);
        editor.add(new Label("Selected"), 0, 0);
        editor.add(selectedNodeLabel, 1, 0);
        editor.add(new Label("Value"), 0, 1);
        editor.add(selectedValueArea, 1, 1);
        editor.add(applyValueButton, 1, 2);
        editor.add(new Label("Child"), 0, 3);
        editor.add(newTagNameField, 1, 3);
        editor.add(new Label("Text"), 0, 4);
        editor.add(newTagValueField, 1, 4);
        editor.add(addTagButton, 1, 5);
        editor.add(removeTagButton, 1, 6);
        GridPane.setHgrow(selectedValueArea, Priority.ALWAYS);
        GridPane.setHgrow(newTagNameField, Priority.ALWAYS);
        GridPane.setHgrow(newTagValueField, Priority.ALWAYS);

        VBox panel = new VBox(8, new Label("XML Metadata"), xmlBlockCombo, xmlTree, editor);
        panel.setPadding(new Insets(10));
        VBox.setVgrow(xmlTree, Priority.ALWAYS);
        return panel;
    }

    private TabPane buildTabs() {
        readableMetadata.setEditable(false);
        readableMetadata.setWrapText(false);
        logArea.setEditable(false);
        logArea.setWrapText(false);

        TabPane tabs = new TabPane();
        tabs.getTabs().add(new Tab("Readable Metadata", readableMetadata));
        tabs.getTabs().add(new Tab("Frames / Channels", buildFrameChannelTab()));
        tabs.getTabs().add(new Tab("Images", buildImageTab()));
        tabs.getTabs().add(new Tab("Binary Sections", sectionsTable));
        tabs.getTabs().add(new Tab("Logs", logArea));
        tabs.getTabs().forEach(tab -> tab.setClosable(false));
        return tabs;
    }

    private Parent buildImageTab() {
        imageView.setPreserveRatio(true);
        imageView.setSmooth(true);
        imageView.setFitWidth(720);
        imageView.setFitHeight(560);

        Button exportImageButton = new Button("Export Image");
        exportImageButton.setOnAction(event -> exportSelectedImage());

        VBox left = new VBox(8, new Label("Standard Embedded Images"), imageList, exportImageButton);
        left.setPadding(new Insets(10));
        left.setMinWidth(260);
        VBox.setVgrow(imageList, Priority.ALWAYS);

        BorderPane preview = new BorderPane(imageView);
        preview.setPadding(new Insets(10));

        SplitPane split = new SplitPane(left, preview);
        split.setDividerPositions(0.28);
        return split;
    }

    private Parent buildFrameChannelTab() {
        channelDetails.setEditable(false);
        channelDetails.setWrapText(false);
        channelImageView.setPreserveRatio(true);
        channelImageView.setSmooth(true);
        channelImageView.setFitWidth(420);
        channelImageView.setFitHeight(260);
        frameChannelSummary.setEditable(false);
        frameChannelSummary.setWrapText(false);

        VBox left = new VBox(8, new Label("Channels"), channelList);
        left.setPadding(new Insets(10));
        left.setMinWidth(300);
        VBox.setVgrow(channelList, Priority.ALWAYS);

        TabPane detailsTabs = new TabPane();
        Tab selected = new Tab("Selected Channel", channelDetails);
        Tab images = new Tab("Channel Images", buildChannelImagePane());
        Tab all = new Tab("All Frame / Channel Metadata", frameChannelSummary);
        selected.setClosable(false);
        images.setClosable(false);
        all.setClosable(false);
        detailsTabs.getTabs().addAll(selected, images, all);

        SplitPane split = new SplitPane(left, detailsTabs);
        split.setDividerPositions(0.28);
        return split;
    }

    private Parent buildChannelImagePane() {
        Label note = new Label("Decoded image streams mapped to the selected channel.");
        VBox listPanel = new VBox(8, note, channelImageList);
        listPanel.setPadding(new Insets(10));
        listPanel.setMinWidth(320);
        VBox.setVgrow(channelImageList, Priority.ALWAYS);

        BorderPane preview = new BorderPane(channelImageView);
        preview.setPadding(new Insets(10));

        SplitPane split = new SplitPane(listPanel, preview);
        split.setDividerPositions(0.35);
        return split;
    }

    private Parent buildStatusBar() {
        HBox bar = new HBox(16, statusLabel, xsdLabel);
        bar.setPadding(new Insets(6, 10, 6, 10));
        return bar;
    }

    private void configureTables() {
        TableColumn<BinaryBlock, String> id = new TableColumn<>("ID");
        id.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().id()));
        id.setPrefWidth(90);

        TableColumn<BinaryBlock, String> type = new TableColumn<>("Type");
        type.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().type().name()));
        type.setPrefWidth(150);

        TableColumn<BinaryBlock, String> offset = new TableColumn<>("Offset");
        offset.setCellValueFactory(data -> new SimpleStringProperty("0x%X".formatted(data.getValue().offset())));
        offset.setPrefWidth(130);

        TableColumn<BinaryBlock, String> length = new TableColumn<>("Length");
        length.setCellValueFactory(data -> new SimpleStringProperty("%,d".formatted(data.getValue().length())));
        length.setPrefWidth(110);

        TableColumn<BinaryBlock, String> description = new TableColumn<>("Description");
        description.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().description()));
        description.setPrefWidth(420);

        sectionsTable.getColumns().add(id);
        sectionsTable.getColumns().add(type);
        sectionsTable.getColumns().add(offset);
        sectionsTable.getColumns().add(length);
        sectionsTable.getColumns().add(description);
        sectionsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
    }

    private void configureImageViewer() {
        imageList.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> {
            if (newValue == null) {
                imageView.setImage(null);
                return;
            }
            try {
                Image image = newValue.toJavaFxImage();
                if (image.isError()) {
                    imageView.setImage(null);
                    logger.warn("Preview unavailable for " + newValue + ". Export still works.");
                } else {
                    imageView.setImage(image);
                    logger.info("Displayed image " + newValue + ".");
                }
            } catch (Exception ex) {
                imageView.setImage(null);
                logger.warn("Preview unavailable for " + newValue + ".");
            }
        });
    }

    private void configureChannelViewer() {
        channelList.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> {
            if (newValue == null) {
                channelDetails.setText("No channel selected.");
                channelImageList.setItems(FXCollections.emptyObservableList());
                channelImageView.setImage(null);
            } else {
                ensureChannelImagesLoaded(newValue);
                channelDetails.setText(newValue.details());
                channelImageList.setItems(FXCollections.observableArrayList(newValue.images()));
                if (!newValue.images().isEmpty()) {
                    channelImageList.getSelectionModel().select(0);
                } else {
                    channelImageView.setImage(null);
                }
                logger.info("Displayed " + newValue.name() + ".");
            }
        });
        channelImageList.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> {
            if (newValue == null) {
                channelImageView.setImage(null);
                return;
            }
            try {
                Image image = newValue.toJavaFxImage();
                channelImageView.setImage(image.isError() ? null : image);
            } catch (Exception ex) {
                channelImageView.setImage(null);
            }
        });
    }

    private void ensureChannelImagesLoaded(ChannelGroup group) {
        if (!group.images().isEmpty() || currentFile == null || group.nodePath() == null) {
            return;
        }
        Set<String> identifiers = identifiersFor(group.nodePath().node());
        if (identifiers.isEmpty()) {
            return;
        }
        for (String channelId : identifiers) {
            try {
                XmlBlock frameBlock = frameBlockForChannelId(channelId).orElse(group.nodePath().block());
                List<ImageBlock> decoded = RawChannelImageExtractor.extractForChannel(
                        currentFile.path(), currentFile.size(), frameBlock, channelId);
                if (!decoded.isEmpty()) {
                    group.images().addAll(decoded);
                    currentFile.imageBlocks().addAll(decoded);
                    logger.info("Decoded " + decoded.size() + " raw image(s) for " + group.name() + ".");
                    return;
                }
            } catch (IOException ex) {
                logger.error("Unable to decode raw channel image for " + group.name() + ".", ex);
            }
        }
    }

    private Optional<XmlBlock> frameBlockForChannelId(String channelId) {
        if (currentFile == null || channelId == null || channelId.isBlank()) {
            return Optional.empty();
        }
        for (XmlBlock block : currentFile.xmlBlocks()) {
            Element root = block.document().getDocumentElement();
            if (root.getNodeName().toLowerCase(Locale.ROOT).contains("frameproperties")
                    && containsChannelId(root, channelId)) {
                return Optional.of(block);
            }
        }
        return Optional.empty();
    }

    private boolean containsChannelId(Node node, String channelId) {
        if (node.hasAttributes()) {
            NamedNodeMap attributes = node.getAttributes();
            for (int i = 0; i < attributes.getLength(); i++) {
                Node attribute = attributes.item(i);
                if (attribute.getNodeName().equalsIgnoreCase("channelId")
                        && channelId.equals(attribute.getNodeValue())) {
                    return true;
                }
            }
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (containsChannelId(children.item(i), channelId)) {
                return true;
            }
        }
        return false;
    }

    private void configureXmlSelection() {
        xmlBlockCombo.setOnAction(event -> rebuildXmlTree(xmlBlockCombo.getValue()));
        xmlTree.getSelectionModel().selectedItemProperty().addListener((obs, oldItem, newItem) -> {
            if (newItem == null || newItem.getValue() == null) {
                selectedNodeLabel.setText("No XML node selected");
                selectedValueArea.clear();
                return;
            }
            XmlNodeRef ref = newItem.getValue();
            selectedNodeLabel.setText(ref.toString());
            selectedValueArea.setText(extractEditableValue(ref.node()));
            updateNewTagPrompt(ref.node());
        });
    }

    private void openOir() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Open Olympus OIR File");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Olympus OIR Files", "*.oir"),
                new FileChooser.ExtensionFilter("All Files", "*.*")
        );
        File file = chooser.showOpenDialog(stage);
        if (file == null) {
            return;
        }
        parseFile(file.toPath());
    }

    private void parseFile(Path path) {
        progress.setVisible(true);
        statusLabel.setText("Parsing " + path.getFileName() + "...");
        Task<OirFile> task = new Task<>() {
            @Override
            protected OirFile call() throws ParseException {
                return parser.parse(path, logger::info);
            }
        };
        task.setOnSucceeded(event -> {
            progress.setVisible(false);
            currentFile = task.getValue();
            populateFromCurrentFile();
            logger.info("Finished parsing " + path.getFileName() + ".");
        });
        task.setOnFailed(event -> {
            progress.setVisible(false);
            Throwable error = task.getException();
            logger.error("Failed to parse " + path.getFileName() + ".", error);
            showError("Unable to parse OIR file", error.getMessage());
            statusLabel.setText("Parsing failed.");
        });
        Thread thread = new Thread(task, "oir-parser");
        thread.setDaemon(true);
        thread.start();
    }

    private void populateFromCurrentFile() {
        generateAndLoadXsdFiles();
        xmlBlockCombo.setItems(FXCollections.observableArrayList(currentFile.xmlBlocks()));
        imageList.setItems(FXCollections.observableArrayList(currentFile.imageBlocks()));
        sectionsTable.setItems(FXCollections.observableArrayList(currentFile.sections()));
        channelList.setItems(FXCollections.observableArrayList(buildChannelGroups()));
        if (!currentFile.xmlBlocks().isEmpty()) {
            xmlBlockCombo.getSelectionModel().select(0);
            rebuildXmlTree(currentFile.xmlBlocks().get(0));
        } else {
            xmlTree.setRoot(null);
            readableMetadata.setText("No XML metadata blocks were discovered.");
        }
        frameChannelSummary.setText(buildFrameChannelSummary());
        if (!channelList.getItems().isEmpty()) {
            channelList.getSelectionModel().select(0);
        }
        currentFile.thumbnail().ifPresent(block -> imageList.getSelectionModel().select(block));
        statusLabel.setText("Loaded %s: %d XML block(s), %d image block(s), %d section(s)."
                .formatted(currentFile.path().getFileName(), currentFile.xmlBlocks().size(),
                        currentFile.imageBlocks().size(), currentFile.sections().size()));
        currentFile.validationMessages().forEach(logger::info);
    }

    private void rebuildXmlTree(XmlBlock block) {
        if (block == null) {
            xmlTree.setRoot(null);
            return;
        }
        TreeItem<XmlNodeRef> rootItem = new TreeItem<>(new XmlNodeRef(block, block.document(), block.id()));
        rootItem.getChildren().add(buildTreeItem(block, block.document().getDocumentElement()));
        rootItem.setExpanded(true);
        xmlTree.setRoot(rootItem);
        xmlTree.getRoot().getChildren().forEach(item -> item.setExpanded(true));
        readableMetadata.setText(buildReadableMetadata(block));
        searchMatches.clear();
        searchIndex = -1;
        logger.info("Displayed XML block " + block.id() + ".");
    }

    private TreeItem<XmlNodeRef> buildTreeItem(XmlBlock block, Node node) {
        TreeItem<XmlNodeRef> item = new TreeItem<>(new XmlNodeRef(block, node, labelFor(node)));
        if (node.hasAttributes()) {
            NamedNodeMap attributes = node.getAttributes();
            for (int i = 0; i < attributes.getLength(); i++) {
                Node attribute = attributes.item(i);
                item.getChildren().add(new TreeItem<>(new XmlNodeRef(block, attribute, "@" + attribute.getNodeName() + " = " + attribute.getNodeValue())));
            }
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                item.getChildren().add(buildTreeItem(block, child));
            } else if (child.getNodeType() == Node.TEXT_NODE && !child.getTextContent().isBlank()) {
                item.getChildren().add(new TreeItem<>(new XmlNodeRef(block, child, "#text = " + compact(child.getTextContent()))));
            }
        }
        return item;
    }

    private String labelFor(Node node) {
        if (node.getNodeType() == Node.ELEMENT_NODE) {
            String value = leafText(node).map(text -> " = " + compact(text)).orElse("");
            return "<" + node.getNodeName() + ">" + value;
        }
        return node.getNodeName();
    }

    private String buildReadableMetadata(XmlBlock block) {
        StringBuilder builder = new StringBuilder();
        builder.append("File: ").append(currentFile.path()).append(System.lineSeparator());
        builder.append("XML block: ").append(block.id()).append(System.lineSeparator());
        builder.append("Offset: 0x").append(Long.toHexString(block.offset()).toUpperCase(Locale.ROOT)).append(System.lineSeparator());
        builder.append("Original allocation: ").append(block.length()).append(" bytes").append(System.lineSeparator());
        builder.append(System.lineSeparator());
        appendReadableNode(builder, block.document().getDocumentElement(), "/" + block.document().getDocumentElement().getNodeName());
        return builder.toString();
    }

    private String buildFrameChannelSummary() {
        if (currentFile == null || currentFile.xmlBlocks().isEmpty()) {
            return "No XML metadata is loaded.";
        }
        StringBuilder builder = new StringBuilder();
        builder.append("Frame / channel metadata summary").append(System.lineSeparator());
        builder.append("File: ").append(currentFile.path()).append(System.lineSeparator());
        builder.append("XML blocks scanned: ").append(currentFile.xmlBlocks().size()).append(System.lineSeparator());
        builder.append(System.lineSeparator());

        int[] matchCount = {0};
        for (XmlBlock block : currentFile.xmlBlocks()) {
            appendFrameChannelNodes(builder, block, block.document().getDocumentElement(),
                    "/" + block.document().getDocumentElement().getNodeName(), matchCount);
        }
        if (matchCount[0] == 0) {
            builder.append("No XML nodes with names containing frame, channel, imageDefinition, axis, plane, or dimension were found.");
        } else {
            builder.insert(builder.indexOf(System.lineSeparator() + System.lineSeparator()),
                    System.lineSeparator() + "Matches: " + matchCount[0]);
        }
        return builder.toString();
    }

    private List<ChannelGroup> buildChannelGroups() {
        List<NodePath> channelNodes = new ArrayList<>();
        if (currentFile == null) {
            return List.of();
        }
        for (XmlBlock block : currentFile.xmlBlocks()) {
            Element rootElement = block.document().getDocumentElement();
            collectNamedNodes(block, rootElement, "/" + rootElement.getNodeName(), channelNodes, true);
        }

        List<ChannelGroup> groups = new ArrayList<>();
        int index = 1;
        for (NodePath nodePath : channelNodes) {
            String channelName = firstNamedLeaf(nodePath.node()).orElse(nodePath.node().getNodeName());
            String title = "Channel " + index + " - " + compact(channelName);
            groups.add(new ChannelGroup(title, buildChannelDetails(index, nodePath), new ArrayList<>(imagesForChannel(index, nodePath)), nodePath));
            index++;
        }

        if (groups.isEmpty()) {
            List<NodePath> frameNodes = new ArrayList<>();
            for (XmlBlock block : currentFile.xmlBlocks()) {
                Element rootElement = block.document().getDocumentElement();
                collectNamedNodes(block, rootElement, "/" + rootElement.getNodeName(), frameNodes, false);
            }
            for (NodePath nodePath : frameNodes) {
                groups.add(new ChannelGroup("Frame/Image Metadata " + index, buildChannelDetails(index, nodePath), new ArrayList<>(imagesForChannel(index, nodePath)), nodePath));
                index++;
            }
        }

        if (groups.isEmpty()) {
            groups.add(new ChannelGroup("No channels found", "No channel or frame nodes were found in XML metadata.", new ArrayList<>(), null));
        }
        return groups;
    }

    private List<ImageBlock> imagesForChannel(int channelIndex, NodePath nodePath) {
        if (currentFile == null || currentFile.imageBlocks().isEmpty()) {
            return List.of();
        }
        Set<String> identifiers = identifiersFor(nodePath.node());
        List<ImageBlock> mapped = new ArrayList<>();
        for (ImageBlock imageBlock : currentFile.imageBlocks()) {
            if (imageBlock instanceof RawImageBlock rawImageBlock && identifiers.contains(rawImageBlock.channelId())) {
                mapped.add(imageBlock);
            }
        }
        return mapped;
    }

    private Set<String> identifiersFor(Node node) {
        Set<String> identifiers = new LinkedHashSet<>();
        if (node.hasAttributes()) {
            NamedNodeMap attributes = node.getAttributes();
            for (int i = 0; i < attributes.getLength(); i++) {
                Node attribute = attributes.item(i);
                String name = attribute.getNodeName().toLowerCase(Locale.ROOT);
                if (name.contains("channelid") || name.equals("id")) {
                    identifiers.add(attribute.getNodeValue());
                }
            }
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                String name = child.getNodeName().toLowerCase(Locale.ROOT);
                if (name.contains("channelid") || name.endsWith(":id") || name.equals("id")) {
                    leafText(child).ifPresent(identifiers::add);
                }
            }
        }
        firstNamedLeaf(node).flatMap(this::channelIdForDisplayName).ifPresent(identifiers::add);
        return identifiers;
    }

    private Optional<String> channelIdForDisplayName(String name) {
        String normalized = name == null ? "" : name.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("CH\\d+")) {
            return Optional.empty();
        }
        int index;
        try {
            index = Integer.parseInt(normalized.substring(2));
        } catch (NumberFormatException ex) {
            return Optional.empty();
        }
        List<String> channelIds = firstFrameChannelIds();
        if (index < 1 || index > channelIds.size()) {
            return Optional.empty();
        }
        return Optional.of(channelIds.get(index - 1));
    }

    private List<String> firstFrameChannelIds() {
        if (currentFile == null) {
            return List.of();
        }
        for (XmlBlock block : currentFile.xmlBlocks()) {
            Element root = block.document().getDocumentElement();
            if (root.getNodeName().toLowerCase(Locale.ROOT).contains("frameproperties")) {
                List<String> channelIds = new ArrayList<>();
                collectChannelIds(root, channelIds);
                if (!channelIds.isEmpty()) {
                    return channelIds;
                }
            }
        }
        return List.of();
    }

    private void collectChannelIds(Node node, List<String> channelIds) {
        if (node.getNodeType() == Node.ELEMENT_NODE
                && node.getNodeName().toLowerCase(Locale.ROOT).contains("channelimagedefinition")
                && node.hasAttributes()) {
            NamedNodeMap attributes = node.getAttributes();
            Node channelId = attributes.getNamedItem("channelId");
            if (channelId != null && !channelId.getNodeValue().isBlank()) {
                channelIds.add(channelId.getNodeValue());
            }
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            collectChannelIds(children.item(i), channelIds);
        }
    }

    private int countChannelNodes() {
        if (currentFile == null) {
            return 0;
        }
        int count = 0;
        for (XmlBlock block : currentFile.xmlBlocks()) {
            count += countNamedNodes(block.document().getDocumentElement(), true);
        }
        return count;
    }

    private int countNamedNodes(Node node, boolean channelOnly) {
        int count = 0;
        if (node.getNodeType() == Node.ELEMENT_NODE) {
            String name = node.getNodeName().toLowerCase(Locale.ROOT);
            boolean match = channelOnly
                    ? name.contains("channel")
                    : name.contains("frame") || name.contains("image") || name.contains("axis") || name.contains("dimension");
            if (match) {
                count++;
            }
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                count += countNamedNodes(child, channelOnly);
            }
        }
        return count;
    }

    private String buildChannelDetails(int index, NodePath nodePath) {
        StringBuilder builder = new StringBuilder();
        builder.append("Channel ").append(index).append(System.lineSeparator());
        builder.append("XML block: ").append(nodePath.block().id()).append(System.lineSeparator());
        builder.append("Offset: 0x").append(Long.toHexString(nodePath.block().offset()).toUpperCase(Locale.ROOT)).append(System.lineSeparator());
        builder.append("Path: ").append(nodePath.path()).append(System.lineSeparator());
        builder.append(System.lineSeparator());
        builder.append("Channel metadata").append(System.lineSeparator());
        appendNodeAttributes(builder, nodePath.node());
        appendLeafChildren(builder, nodePath.node());
        builder.append(System.lineSeparator());
        builder.append("Images / frames / dimensions under this channel").append(System.lineSeparator());
        appendRelatedImageFrameNodes(builder, nodePath.node(), nodePath.path(), 0, new int[]{0});
        List<ImageBlock> mappedImages = imagesForChannel(index, nodePath);
        builder.append(System.lineSeparator()).append("Decoded channel image streams").append(System.lineSeparator());
        if (mappedImages.isEmpty()) {
            builder.append("  No decoded standard image stream is uniquely mapped to this channel.")
                    .append(System.lineSeparator());
            if (currentFile != null && !currentFile.imageBlocks().isEmpty()) {
                long rawCount = currentFile.imageBlocks().stream().filter(RawImageBlock.class::isInstance).count();
                builder.append("  The OIR contains ")
                        .append(currentFile.imageBlocks().size())
                        .append(" image stream(s), including ")
                        .append(rawCount)
                        .append(" raw channel image stream(s), but none match this channel id.")
                        .append(System.lineSeparator());
            }
        } else {
            for (ImageBlock imageBlock : mappedImages) {
                builder.append("  ")
                        .append(imageBlock)
                        .append(" (mapped by decoded stream order)")
                        .append(System.lineSeparator());
            }
        }
        return builder.toString();
    }

    private void collectNamedNodes(XmlBlock block, Node node, String path, List<NodePath> result, boolean channelOnly) {
        if (node.getNodeType() == Node.ELEMENT_NODE) {
            String name = node.getNodeName().toLowerCase(Locale.ROOT);
            boolean match = channelOnly
                    ? name.contains("channel")
                    : name.contains("frame") || name.contains("image") || name.contains("axis") || name.contains("dimension");
            if (match) {
                result.add(new NodePath(block, node, path));
            }
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                collectNamedNodes(block, child, path + "/" + child.getNodeName(), result, channelOnly);
            }
        }
    }

    private Optional<String> firstNamedLeaf(Node node) {
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE && child.getNodeName().toLowerCase(Locale.ROOT).contains("name")) {
                Optional<String> text = leafText(child);
                if (text.isPresent()) {
                    return text;
                }
            }
        }
        if (node.hasAttributes()) {
            NamedNodeMap attributes = node.getAttributes();
            for (int i = 0; i < attributes.getLength(); i++) {
                Node attribute = attributes.item(i);
                if (attribute.getNodeName().toLowerCase(Locale.ROOT).contains("name")) {
                    return Optional.of(attribute.getNodeValue());
                }
            }
        }
        return Optional.empty();
    }

    private void appendRelatedImageFrameNodes(StringBuilder builder, Node node, String path, int depth, int[] count) {
        if (count[0] >= 500) {
            return;
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            String name = child.getNodeName().toLowerCase(Locale.ROOT);
            String childPath = path + "/" + child.getNodeName();
            if (name.contains("frame") || name.contains("image") || name.contains("axis")
                    || name.contains("dimension") || name.contains("param")) {
                count[0]++;
                builder.append("  ").append(childPath).append(System.lineSeparator());
                appendNodeAttributes(builder, child);
                appendLeafChildren(builder, child);
            }
            if (depth < 8) {
                appendRelatedImageFrameNodes(builder, child, childPath, depth + 1, count);
            }
        }
        if (count[0] == 0 && depth == 0) {
            builder.append("  No nested frame/image metadata was found directly below this channel node.")
                    .append(System.lineSeparator());
        }
        if (count[0] == 500) {
            builder.append("  Output truncated after 500 related nodes.").append(System.lineSeparator());
            count[0]++;
        }
    }

    private void appendFrameChannelNodes(StringBuilder builder, XmlBlock block, Node node, String path, int[] matchCount) {
        if (matchCount[0] >= 5000) {
            return;
        }
        if (isFrameChannelNode(node)) {
            matchCount[0]++;
            builder.append(block.id())
                    .append(" @ 0x")
                    .append(Long.toHexString(block.offset()).toUpperCase(Locale.ROOT))
                    .append(" ")
                    .append(path)
                    .append(System.lineSeparator());
            appendNodeAttributes(builder, node);
            appendLeafChildren(builder, node);
            builder.append(System.lineSeparator());
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                appendFrameChannelNodes(builder, block, child, path + "/" + child.getNodeName(), matchCount);
            }
        }
        if (matchCount[0] == 5000) {
            builder.append("Output truncated after 5000 frame/channel-related nodes. Use XML search for more detail.")
                    .append(System.lineSeparator());
            matchCount[0]++;
        }
    }

    private boolean isFrameChannelNode(Node node) {
        if (node.getNodeType() != Node.ELEMENT_NODE) {
            return false;
        }
        String name = node.getNodeName().toLowerCase(Locale.ROOT);
        return name.contains("frame")
                || name.contains("channel")
                || name.contains("imagedefinition")
                || name.contains("axis")
                || name.contains("plane")
                || name.contains("dimension");
    }

    private void appendNodeAttributes(StringBuilder builder, Node node) {
        if (!node.hasAttributes()) {
            return;
        }
        NamedNodeMap attributes = node.getAttributes();
        for (int i = 0; i < attributes.getLength(); i++) {
            Node attribute = attributes.item(i);
            builder.append("  @")
                    .append(attribute.getNodeName())
                    .append(" = ")
                    .append(attribute.getNodeValue())
                    .append(System.lineSeparator());
        }
    }

    private void appendLeafChildren(StringBuilder builder, Node node) {
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                leafText(child).ifPresent(text -> builder.append("  ")
                        .append(child.getNodeName())
                        .append(" = ")
                        .append(text)
                        .append(System.lineSeparator()));
            }
        }
    }

    private void appendReadableNode(StringBuilder builder, Node node, String path) {
        if (node.hasAttributes()) {
            NamedNodeMap attributes = node.getAttributes();
            for (int i = 0; i < attributes.getLength(); i++) {
                Node attribute = attributes.item(i);
                builder.append(path).append("/@").append(attribute.getNodeName()).append(" = ")
                        .append(attribute.getNodeValue()).append(System.lineSeparator());
            }
        }
        leafText(node).ifPresent(text -> builder.append(path).append(" = ").append(text).append(System.lineSeparator()));
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                appendReadableNode(builder, child, path + "/" + child.getNodeName());
            }
        }
    }

    private Optional<String> leafText(Node node) {
        NodeList children = node.getChildNodes();
        boolean hasElement = false;
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                hasElement = true;
            } else if (child.getNodeType() == Node.TEXT_NODE) {
                text.append(child.getTextContent());
            }
        }
        String value = text.toString().trim();
        return !hasElement && !value.isBlank() ? Optional.of(value) : Optional.empty();
    }

    private String extractEditableValue(Node node) {
        if (node.getNodeType() == Node.ATTRIBUTE_NODE) {
            return node.getNodeValue();
        }
        if (node.getNodeType() == Node.TEXT_NODE) {
            return node.getTextContent();
        }
        if (node.getNodeType() == Node.ELEMENT_NODE) {
            return leafText(node).orElse("");
        }
        return "";
    }

    private void applySelectedValue() {
        TreeItem<XmlNodeRef> item = xmlTree.getSelectionModel().getSelectedItem();
        if (item == null || item.getValue() == null) {
            showInfo("Select an XML node first.");
            return;
        }
        Node node = item.getValue().node();
        if (node.getNodeType() == Node.ELEMENT_NODE && hasElementChild(node)) {
            showError("Cannot replace complex element text", "Select a leaf element, text node, or attribute.");
            return;
        }
        XmlBlock block = item.getValue().block();
        if (node.getNodeType() == Node.ATTRIBUTE_NODE) {
            String oldValue = node.getNodeValue();
            node.setNodeValue(selectedValueArea.getText());
            if (!validateEditedXmlIfXsdLoaded(block, "Edited XML attribute is not valid against the loaded XSD.")) {
                node.setNodeValue(oldValue);
                return;
            }
        } else {
            String oldValue = node.getTextContent();
            xmlService.updateTextValue(node, selectedValueArea.getText());
            if (!validateEditedXmlIfXsdLoaded(block, "Edited XML value is not valid against the loaded XSD.")) {
                node.setTextContent(oldValue);
                return;
            }
        }
        rebuildXmlTree(block);
        readableMetadata.setText(buildReadableMetadata(block));
        frameChannelSummary.setText(buildFrameChannelSummary());
        logger.info("Updated XML value in " + block.id() + ".");
    }

    private void addTagToSelectedElement() {
        TreeItem<XmlNodeRef> item = xmlTree.getSelectionModel().getSelectedItem();
        if (item == null || item.getValue() == null) {
            showInfo("Select a parent XML element first.");
            return;
        }
        String tagName = newTagNameField.getText().trim();
        if (!tagName.matches("[A-Za-z_][A-Za-z0-9_.:-]*")) {
            showError("Invalid XML tag name", "Use a valid XML element name, for example AcquisitionNote.");
            return;
        }
        Element parent = resolveParentElement(item.getValue().node());
        if (parent == null) {
            showError("Cannot add tag here", "Select an XML element or one of its child text/attribute nodes.");
            return;
        }
        Set<String> allowedChildren = allowedChildNames(parent);
        boolean schemaKnownTag = allowedChildren.contains(tagName);
        if (!confirmAddTag(parent, tagName, schemaKnownTag, allowedChildren)) {
            logger.info("User cancelled adding XML tag <" + tagName + "> under <" + parent.getNodeName() + ">.");
            return;
        }
        XmlBlock block = item.getValue().block();
        Document document = block.document();
        Element child = xmlService.addChildElement(document, parent, tagName, newTagValueField.getText());
        if (!refreshSchemaFor(block)) {
            parent.removeChild(child);
            return;
        }
        if (!validateEditedXmlIfXsdLoaded(block, "New XML tag <" + tagName + "> is not valid against the loaded XSD.")) {
            parent.removeChild(child);
            refreshSchemaFor(block);
            return;
        }
        rebuildXmlTree(block);
        frameChannelSummary.setText(buildFrameChannelSummary());
        logger.info("Added XML tag <" + tagName + "> in " + block.id() + " and updated its XSD.");
        newTagNameField.clear();
        newTagValueField.clear();
    }

    private void removeSelectedTag() {
        TreeItem<XmlNodeRef> item = xmlTree.getSelectionModel().getSelectedItem();
        if (item == null || item.getValue() == null) {
            showInfo("Select an XML tag to remove.");
            return;
        }
        Element element = resolveRemovableElement(item.getValue().node());
        if (element == null) {
            showError("Cannot remove tag", "Select a removable XML element. Root elements and attributes cannot be removed here.");
            return;
        }
        XmlBlock block = item.getValue().block();
        if (!confirm("Remove XML tag?",
                "Remove <" + element.getNodeName() + "> from the OIR XML metadata and update the XSD file also?")) {
            logger.info("User cancelled removing XML tag <" + element.getNodeName() + ">.");
            return;
        }
        Node parent = element.getParentNode();
        Node nextSibling = element.getNextSibling();
        xmlService.removeElement(element);
        if (!refreshSchemaFor(block)) {
            parent.insertBefore(element, nextSibling);
            return;
        }
        if (!validateEditedXmlIfXsdLoaded(block, "Removed XML tag <" + element.getNodeName() + "> is not valid against the loaded XSD.")) {
            parent.insertBefore(element, nextSibling);
            refreshSchemaFor(block);
            return;
        }
        rebuildXmlTree(block);
        readableMetadata.setText(buildReadableMetadata(block));
        frameChannelSummary.setText(buildFrameChannelSummary());
        logger.info("Removed XML tag <" + element.getNodeName() + "> from " + block.id() + " and updated its XSD.");
    }

    private boolean confirmAddTag(Element parent, String tagName, boolean schemaKnownTag, Set<String> allowedChildren) {
        String message;
        if (schemaKnownTag) {
            message = "The tag <" + tagName + "> is known under <" + parent.getNodeName() + ">."
                    + System.lineSeparator()
                    + "Do you confirm this is the proper tag to add to the OIR XML and XSD?";
        } else if (allowedChildren.isEmpty()) {
            message = "The selected element <" + parent.getNodeName() + "> has no known child tags in the current OIR schema."
                    + System.lineSeparator()
                    + "If you confirm, the app will add <" + tagName + "> to the OIR XML and regenerate the XSD with this tag.";
        } else {
            message = "The tag <" + tagName + "> is not currently listed under <" + parent.getNodeName() + ">."
                    + System.lineSeparator()
                    + "Known child examples: " + compact(String.join(", ", allowedChildren))
                    + System.lineSeparator()
                    + "If you confirm this is a proper tag, the app will add it to the OIR XML and regenerate the XSD.";
        }
        return confirm("Confirm XML tag", message);
    }

    private void updateNewTagPrompt(Node selectedNode) {
        Element parent = resolveParentElement(selectedNode);
        if (parent == null) {
            newTagNameField.setPromptText("Select an XML element");
            return;
        }
        Set<String> allowed = allowedChildNames(parent);
        if (allowed.isEmpty()) {
            newTagNameField.setPromptText("No child tags allowed here");
        } else {
            newTagNameField.setPromptText("Allowed: " + compact(String.join(", ", allowed)));
        }
    }

    private Set<String> allowedChildNames(Element parent) {
        Set<String> allowed = new LinkedHashSet<>();
        String parentName = parent.getNodeName();
        String parentPath = pathFor(parent);
        if (currentFile == null) {
            collectDirectElementChildNames(parent, allowed);
            return allowed;
        }
        for (XmlBlock block : currentFile.xmlBlocks()) {
            collectAllowedChildNames(block.document().getDocumentElement(), "/" + block.document().getDocumentElement().getNodeName(),
                    parentName, parentPath, allowed);
        }
        return allowed;
    }

    private void collectAllowedChildNames(Node node, String path, String parentName, String parentPath, Set<String> allowed) {
        if (node.getNodeType() == Node.ELEMENT_NODE
                && (path.equals(parentPath) || node.getNodeName().equals(parentName))) {
            collectDirectElementChildNames(node, allowed);
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                collectAllowedChildNames(child, path + "/" + child.getNodeName(), parentName, parentPath, allowed);
            }
        }
    }

    private void collectDirectElementChildNames(Node node, Set<String> allowed) {
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                allowed.add(child.getNodeName());
            }
        }
    }

    private String pathFor(Node node) {
        List<String> names = new ArrayList<>();
        Node cursor = node;
        while (cursor != null && cursor.getNodeType() == Node.ELEMENT_NODE) {
            names.add(0, cursor.getNodeName());
            cursor = cursor.getParentNode();
        }
        return "/" + String.join("/", names);
    }

    private Element resolveParentElement(Node node) {
        if (node.getNodeType() == Node.ELEMENT_NODE) {
            return (Element) node;
        }
        Node parent = node.getParentNode();
        return parent != null && parent.getNodeType() == Node.ELEMENT_NODE ? (Element) parent : null;
    }

    private Element resolveRemovableElement(Node node) {
        Element element;
        if (node.getNodeType() == Node.ELEMENT_NODE) {
            element = (Element) node;
        } else if (node.getNodeType() == Node.TEXT_NODE && node.getParentNode() != null
                && node.getParentNode().getNodeType() == Node.ELEMENT_NODE) {
            element = (Element) node.getParentNode();
        } else {
            return null;
        }
        return element == element.getOwnerDocument().getDocumentElement() ? null : element;
    }

    private boolean hasElementChild(Node node) {
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i).getNodeType() == Node.ELEMENT_NODE) {
                return true;
            }
        }
        return false;
    }

    private void selectNextSearchMatch() {
        String query = searchField.getText().trim().toLowerCase(Locale.ROOT);
        if (query.isBlank() || xmlTree.getRoot() == null) {
            return;
        }
        if (searchMatches.isEmpty() || searchIndex < 0) {
            searchMatches.clear();
            collectMatches(xmlTree.getRoot(), query);
            searchIndex = -1;
        }
        if (searchMatches.isEmpty()) {
            logger.info("No XML matches for \"" + query + "\".");
            return;
        }
        searchIndex = (searchIndex + 1) % searchMatches.size();
        TreeItem<XmlNodeRef> match = searchMatches.get(searchIndex);
        expandParents(match);
        xmlTree.getSelectionModel().select(match);
        xmlTree.scrollTo(xmlTree.getRow(match));
        logger.info("Selected XML search match %d of %d.".formatted(searchIndex + 1, searchMatches.size()));
    }

    private void collectMatches(TreeItem<XmlNodeRef> item, String query) {
        if (item.getValue() != null && item.getValue().toString().toLowerCase(Locale.ROOT).contains(query)) {
            searchMatches.add(item);
        }
        for (TreeItem<XmlNodeRef> child : item.getChildren()) {
            collectMatches(child, query);
        }
    }

    private void expandParents(TreeItem<?> item) {
        TreeItem<?> cursor = item;
        while (cursor != null) {
            cursor.setExpanded(true);
            cursor = cursor.getParent();
        }
    }

    private void loadXsd() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Load XML Schema");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("XML Schema", "*.xsd"),
                new FileChooser.ExtensionFilter("All Files", "*.*")
        );
        File file = chooser.showOpenDialog(stage);
        if (file == null) {
            return;
        }
        currentXsdPath = file.toPath();
        manualXsdLoaded = true;
        xsdLabel.setText("XSD: " + currentXsdPath.getFileName());
        logger.info("Loaded XSD " + currentXsdPath + ".");
        validateCurrentXml();
    }

    private void validateCurrentXml() {
        XmlBlock block = xmlBlockCombo.getValue();
        if (block == null) {
            showInfo("Open an OIR file with XML metadata first.");
            return;
        }
        Path schemaPath = schemaFor(block);
        if (schemaPath == null) {
            showInfo("No XSD is available for the selected XML block.");
            return;
        }
        String result = xmlService.validate(block.document(), schemaPath);
        logger.info(result);
        showInfo(result);
    }

    private boolean validateEditedXmlIfXsdLoaded(XmlBlock block, String failurePrefix) {
        Path schemaPath = schemaFor(block);
        if (schemaPath == null) {
            logger.warn("XML edit was not XSD-validated because no XSD is available.");
            return true;
        }
        String result = xmlService.validate(block.document(), schemaPath);
        logger.info(result);
        if (result.startsWith("XML is valid")) {
            return true;
        }
        showError("XSD validation failed", failurePrefix + System.lineSeparator() + result);
        return false;
    }

    private Path schemaFor(XmlBlock block) {
        if (manualXsdLoaded && currentXsdPath != null) {
            return currentXsdPath;
        }
        return generatedXsdPaths.get(block);
    }

    private boolean refreshSchemaFor(XmlBlock block) {
        try {
            Path schemaPath = schemaFor(block);
            if (schemaPath == null) {
                schemaPath = generatedSchemaPathFor(block);
                generatedXsdPaths.put(block, schemaPath);
            }
            xmlService.generatePermissiveSchema(block.document(), schemaPath);
            if (!manualXsdLoaded) {
                currentXsdPath = schemaPath;
                xsdLabel.setText("Generated XSDs: " + generatedXsdPaths.size());
            } else {
                xsdLabel.setText("XSD updated: " + schemaPath.getFileName());
            }
            logger.info("Updated XSD " + schemaPath + " from edited XML metadata.");
            return true;
        } catch (IOException ex) {
            logger.error("Unable to update XSD after XML structure change.", ex);
            showError("XSD update failed", ex.getMessage());
            return false;
        }
    }

    private Path generatedSchemaPathFor(XmlBlock block) {
        String fileName = currentFile == null ? "oir-file" : sanitizeFileName(currentFile.path().getFileName().toString());
        int index = currentFile == null ? 1 : currentFile.xmlBlocks().indexOf(block) + 1;
        if (index < 1) {
            index = 1;
        }
        Path outputDir = Path.of("work", "generated-xsd", fileName);
        return outputDir.resolve("%s-%02d.xsd".formatted(block.id().toLowerCase(Locale.ROOT), index));
    }

    private void generateAndLoadXsdFiles() {
        generatedXsdPaths.clear();
        manualXsdLoaded = false;
        currentXsdPath = null;
        if (currentFile == null || currentFile.xmlBlocks().isEmpty()) {
            xsdLabel.setText("No XSD loaded");
            return;
        }
        try {
            Path outputDir = Path.of("work", "generated-xsd", sanitizeFileName(currentFile.path().getFileName().toString()));
            int index = 1;
            for (XmlBlock block : currentFile.xmlBlocks()) {
                Path schemaPath = outputDir.resolve("%s-%02d.xsd".formatted(block.id().toLowerCase(Locale.ROOT), index));
                generatedXsdPaths.put(block, xmlService.generatePermissiveSchema(block.document(), schemaPath));
                index++;
            }
            currentXsdPath = generatedXsdPaths.get(currentFile.xmlBlocks().get(0));
            xsdLabel.setText("Generated XSDs: " + generatedXsdPaths.size());
            logger.info("Generated and loaded " + generatedXsdPaths.size() + " XSD file(s) from loaded OIR metadata.");
        } catch (IOException ex) {
            xsdLabel.setText("XSD generation failed");
            logger.error("Unable to generate XSD files from OIR metadata.", ex);
            showError("XSD generation failed", ex.getMessage());
        }
    }

    private String sanitizeFileName(String value) {
        return value.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private void exportModifiedOir() {
        if (currentFile == null) {
            showInfo("Open an OIR file first.");
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export Modified OIR");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Olympus OIR Files", "*.oir"));
        chooser.setInitialFileName(suggestExportName(currentFile.path().getFileName().toString()));
        File file = chooser.showSaveDialog(stage);
        if (file == null) {
            return;
        }
        try {
            exportService.exportModified(currentFile, file.toPath());
            logger.info("Exported modified OIR to " + file.toPath() + ".");
            showInfo("Export complete: " + file.getName());
        } catch (IOException ex) {
            logger.error("Export failed.", ex);
            showError("Export failed", ex.getMessage());
        }
    }

    private String suggestExportName(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot > 0) {
            return fileName.substring(0, dot) + "-modified" + fileName.substring(dot);
        }
        return fileName + "-modified.oir";
    }

    private void exportSelectedImage() {
        ImageBlock block = imageList.getSelectionModel().getSelectedItem();
        if (block == null) {
            showInfo("Select an image block first.");
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export Embedded Image");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                block.format().name() + " image", "*." + block.format().extension()));
        chooser.setInitialFileName(block.id().toLowerCase(Locale.ROOT) + "." + block.format().extension());
        File file = chooser.showSaveDialog(stage);
        if (file == null) {
            return;
        }
        try {
            Files.write(file.toPath(), block.bytes());
            logger.info("Exported image block " + block.id() + " to " + file.toPath() + ".");
        } catch (IOException ex) {
            logger.error("Unable to export image " + block.id() + ".", ex);
            showError("Image export failed", ex.getMessage());
        }
    }

    private String compact(String value) {
        String normalized = value.replace('\n', ' ').replace('\r', ' ').trim();
        return normalized.length() > 80 ? normalized.substring(0, 77) + "..." : normalized;
    }

    private void showInfo(String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.initOwner(stage);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private boolean confirm(String header, String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.YES, ButtonType.NO);
        alert.initOwner(stage);
        alert.setHeaderText(header);
        return alert.showAndWait().filter(ButtonType.YES::equals).isPresent();
    }

    private void showError(String header, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(stage);
        alert.setHeaderText(header);
        alert.setContentText(message == null ? "No details available." : message);
        alert.showAndWait();
    }

    private record NodePath(XmlBlock block, Node node, String path) {
    }

    private record ChannelGroup(String name, String details, List<ImageBlock> images, NodePath nodePath) {
        @Override
        public String toString() {
            return name;
        }
    }
}
