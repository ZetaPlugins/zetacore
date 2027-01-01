package com.zetaplugins.zetacore.integration.papi;

import me.clip.placeholderapi.PlaceholderAPIPlugin;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import me.clip.placeholderapi.expansion.manager.LocalExpansionManager;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PapiExpansionServiceTest {
    private MockedStatic<Bukkit> bukkit;
    private MockedStatic<PlaceholderAPIPlugin> papi;
    private PluginManager pluginManager;
    private LocalExpansionManager expansionManager;
    private PapiExpansionService service;

    @BeforeEach
    void setUp() {
        pluginManager = mock(PluginManager.class);
        // PlaceholderAPIPlugin reads the server version when its class is initialized
        Server server = mock(Server.class);
        when(server.getBukkitVersion()).thenReturn("1.20.4-R0.1-SNAPSHOT");
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);
        bukkit.when(Bukkit::getServer).thenReturn(server);

        expansionManager = mock(LocalExpansionManager.class);
        PlaceholderAPIPlugin papiPlugin = mock(PlaceholderAPIPlugin.class);
        when(papiPlugin.getLocalExpansionManager()).thenReturn(expansionManager);
        when(pluginManager.getPlugin("PlaceholderAPI")).thenReturn(papiPlugin);
        when(pluginManager.isPluginEnabled("PlaceholderAPI")).thenReturn(true);
        when(expansionManager.register(any(PlaceholderExpansion.class))).thenReturn(true);
        when(expansionManager.unregister(any())).thenReturn(true);

        papi = mockStatic(PlaceholderAPIPlugin.class);
        papi.when(PlaceholderAPIPlugin::getInstance).thenReturn(papiPlugin);

        service = new PapiExpansionService("test", "author", "1.0.0", Logger.getLogger("test"));
    }

    @AfterEach
    void tearDown() {
        papi.close();
        bukkit.close();
    }

    private PlaceholderExpansion registerExpansion() {
        assertTrue(service.register());
        ArgumentCaptor<PlaceholderExpansion> captor = ArgumentCaptor.forClass(PlaceholderExpansion.class);
        verify(expansionManager).register(captor.capture());
        return captor.getValue();
    }

    @Test
    void registeredExpansionPersistsOnReload() {
        assertTrue(registerExpansion().persist());
    }

    @Test
    void registerReportsRejectionByPlaceholderApi() {
        when(expansionManager.register(any(PlaceholderExpansion.class))).thenReturn(false);
        assertFalse(service.register());
        assertFalse(service.unregister());
    }

    @Test
    void unregisterRemovesExpansionOnce() {
        PlaceholderExpansion expansion = registerExpansion();
        when(expansionManager.findExpansionByIdentifier("test")).thenReturn(Optional.of(expansion));

        assertTrue(service.unregister());
        assertFalse(service.unregister());
        verify(expansionManager, times(1)).unregister(expansion);
    }

    @Test
    void unregisterKeepsExpansionOfOtherPlugin() {
        registerExpansion();
        PlaceholderExpansion other = mock(PlaceholderExpansion.class);
        when(expansionManager.findExpansionByIdentifier("test")).thenReturn(Optional.of(other));

        assertFalse(service.unregister());
        verify(expansionManager, never()).unregister(any());
    }

    @Test
    void unregisterDoesNothingIfPlaceholderApiIsDisabled() {
        registerExpansion();
        when(pluginManager.isPluginEnabled("PlaceholderAPI")).thenReturn(false);

        assertFalse(service.unregister());
        verify(expansionManager, never()).unregister(any());
    }

    @Test
    void worksWithoutPlaceholderApiClasses() throws Exception {
        when(pluginManager.getPlugin("PlaceholderAPI")).thenReturn(null);

        Class<?> isolated = Class.forName(PapiExpansionService.class.getName(), true, new NoPapiClassLoader());
        assertNotSame(PapiExpansionService.class, isolated);
        Object instance = isolated.getConstructor(String.class, String.class, String.class, Logger.class)
                .newInstance("test", "author", "1.0.0", Logger.getLogger("test"));

        assertEquals(false, isolated.getMethod("register").invoke(instance));
        assertEquals(false, isolated.getMethod("unregister").invoke(instance));
    }

    /**
     * Loads the integration classes itself and hides all PlaceholderAPI classes.
     */
    private static class NoPapiClassLoader extends ClassLoader {
        NoPapiClassLoader() {
            super(PapiExpansionServiceTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("me.clip.")) throw new ClassNotFoundException(name);
            if (!name.startsWith(PapiExpansionService.class.getPackageName())) return super.loadClass(name, resolve);

            Class<?> loaded = findLoadedClass(name);
            if (loaded != null) return loaded;
            try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                if (in == null) throw new ClassNotFoundException(name);
                byte[] bytes = in.readAllBytes();
                return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException e) {
                throw new ClassNotFoundException(name, e);
            }
        }
    }
}
