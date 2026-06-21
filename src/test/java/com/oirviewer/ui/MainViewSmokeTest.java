package com.oirviewer.ui;

import com.oirviewer.model.OirFile;
import com.oirviewer.model.RawImageBlock;
import com.oirviewer.model.XmlBlock;
import com.oirviewer.service.AppLogger;
import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TabPane;
import javafx.scene.control.ToolBar;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MainViewSmokeTest {
    private static boolean toolkitStarted;

    @TempDir
    Path tempDir;

    @BeforeAll
    static void startToolkit() throws Exception {
        if (toolkitStarted) {
            return;
        }
        CountDownLatch latch = new CountDownLatch(1);
        try {
            Platform.startup(latch::countDown);
        } catch (IllegalStateException alreadyStarted) {
            latch.countDown();
        }
        assertTrue(latch.await(30, TimeUnit.SECONDS));
        toolkitStarted = true;
    }

    @Test
    void constructsMainViewWithToolbarAndTabs() throws Exception {
        AtomicReference<Parent> rootRef = new AtomicReference<>();
        AtomicReference<Throwable> errorRef = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);

        Platform.runLater(() -> {
            try {
                MainView view = new MainView(new Stage(), new AppLogger());
                rootRef.set(view.getRoot());
            } catch (Throwable throwable) {
                errorRef.set(throwable);
            } finally {
                latch.countDown();
            }
        });

        assertTrue(latch.await(10, TimeUnit.SECONDS));
        if (errorRef.get() != null) {
            throw new AssertionError("Unable to construct MainView", errorRef.get());
        }
        Parent root = rootRef.get();
        assertNotNull(root);
        BorderPane borderPane = (BorderPane) root;
        ToolBar toolbar = (ToolBar) borderPane.getTop();
        assertNotNull(toolbar);
        assertTrue(toolbar.getItems().stream().anyMatch(node -> node instanceof Button button
                && "Open OIR".equals(button.getText())));
        SplitPane splitPane = (SplitPane) borderPane.getCenter();
        TabPane tabs = (TabPane) splitPane.getItems().get(1);
        assertNotNull(tabs);
        assertEquals(5, tabs.getTabs().size());
    }

    @Test
    void metadataHelpersProcessSyntheticOirFile() throws Exception {
        MainView view = createViewOnFxThread();
        String xml = frameXml();
        Document document = document(xml);
        XmlBlock block = new XmlBlock("XML-01", 16, xml.length(), "frame",
                StandardCharsets.UTF_8, xml, document);
        OirFile file = new OirFile(tempDir.resolve("synthetic.oir"), 2048);
        file.xmlBlocks().add(block);
        file.imageBlocks().add(new RawImageBlock("RAW", tempDir.resolve("raw.bin"), "t001_0_1",
                "12345678-1234-1234-1234-123456789abc", 100, 2, 2, 8,
                List.of(new RawImageBlock.RawChunk(0, 8))));
        setField(view, "currentFile", file);

        String readable = (String) invoke(view, "buildReadableMetadata", block);
        assertTrue(readable.contains("base:name"));
        String summary = (String) invoke(view, "buildFrameChannelSummary");
        assertTrue(summary.contains("Matches:"));
        List<?> groups = (List<?>) invoke(view, "buildChannelGroups");
        assertFalse(groups.isEmpty());
        assertTrue(groups.get(0).toString().contains("Channel"));

        Element root = document.getDocumentElement();
        Element channel = (Element) document.getElementsByTagName("commonframe:channelImageDefinition").item(0);
        Element name = (Element) document.getElementsByTagName("commonimage:name").item(0);
        assertTrue((Integer) invoke(view, "countChannelNodes") > 0);
        assertTrue((Integer) invoke(view, "countNamedNodes", root, false) > 0);
        assertTrue(((Set<?>) invoke(view, "identifiersFor", channel))
                .contains("12345678-1234-1234-1234-123456789abc"));
        assertEquals(Optional.of("12345678-1234-1234-1234-123456789abc"),
                invoke(view, "channelIdForDisplayName", "CH1"));
        assertEquals(Optional.empty(), invoke(view, "channelIdForDisplayName", "bad"));
        assertEquals(List.of("12345678-1234-1234-1234-123456789abc"),
                invoke(view, "firstFrameChannelIds"));
        assertEquals("<commonimage:name> = CH1", invoke(view, "labelFor", name));
        assertEquals("CH1", invoke(view, "extractEditableValue", name));
        assertTrue(((String) invoke(view, "pathFor", name)).endsWith("/commonimage:name"));
        assertEquals(name, invoke(view, "resolveParentElement", name.getFirstChild()));
        assertEquals(name, invoke(view, "resolveRemovableElement", name.getFirstChild()));
        assertTrue((Boolean) invoke(view, "hasElementChild", root));
        assertTrue(((Set<?>) invoke(view, "allowedChildNames", root)).contains("commonframe:general"));
    }

    private static String frameXml() {
        return "<lsmframe:frameProperties xmlns:lsmframe=\"urn:f\" xmlns:commonframe=\"urn:c\" "
                + "xmlns:base=\"urn:b\" xmlns:commonimage=\"urn:i\" id=\"t001_0_1\">"
                + "<commonframe:general><base:name>t001_0_1</base:name></commonframe:general>"
                + "<commonframe:imageDefinition><base:width>2</base:width><base:height>2</base:height>"
                + "<commonframe:channelImageDefinition channelId=\"12345678-1234-1234-1234-123456789abc\">"
                + "<base:bitCounts>8</base:bitCounts><commonimage:name>CH1</commonimage:name>"
                + "</commonframe:channelImageDefinition></commonframe:imageDefinition>"
                + "</lsmframe:frameProperties>";
    }

    private static Document document(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder()
                .parse(new org.xml.sax.InputSource(new java.io.StringReader(xml)));
    }

    private static Object invoke(MainView view, String name, Object... args) throws Exception {
        Method method = findMethod(name, args);
        method.setAccessible(true);
        return method.invoke(view, args);
    }

    private static MainView createViewOnFxThread() throws Exception {
        AtomicReference<MainView> viewRef = new AtomicReference<>();
        AtomicReference<Throwable> errorRef = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        Platform.runLater(() -> {
            try {
                viewRef.set(new MainView(new Stage(), new AppLogger()));
            } catch (Throwable throwable) {
                errorRef.set(throwable);
            } finally {
                latch.countDown();
            }
        });
        assertTrue(latch.await(30, TimeUnit.SECONDS));
        if (errorRef.get() != null) {
            throw new AssertionError("Unable to construct MainView", errorRef.get());
        }
        return viewRef.get();
    }

    private static Method findMethod(String name, Object[] args) {
        for (Method method : MainView.class.getDeclaredMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == args.length) {
                return method;
            }
        }
        throw new IllegalArgumentException("No method " + name);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = MainView.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Object getField(Object target, String name) throws Exception {
        Field field = MainView.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void setTextField(MainView view, String name, String value) throws Exception {
        Field field = MainView.class.getDeclaredField(name);
        field.setAccessible(true);
        ((javafx.scene.control.TextField) field.get(view)).setText(value);
    }
}
