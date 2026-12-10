package gps;

import static gps.ConfigOverrides.override;
import java.awt.*;
import net.runelite.client.config.*;

/**
 * The display settings the overlays read every frame (plan step L24, out of the plugin
 * class): one immutable snapshot, taken from the config (with any plugin-message override
 * applied) at startup and again on every config change, so a render never sees a half-updated
 * set and never touches the config proxy.
 */
final class OverlaySettings {
    final boolean drawMap;
    final boolean drawMinimap;
    final boolean drawTiles;
    final boolean drawRecalculationRanges;
    final boolean showTransportInfo;
    final boolean showBankPickupInfo;
    final Color colourPath;
    final Color colourPathSailing;
    final Color colourPathBlocked;
    final Color colourPathCalculating;
    final Color colourPathUnreachable;
    final Color colourText;
    final Color colourTeleportPulse;
    final Color colourOverlayAccent;
    final Color colourRouteItem;
    final boolean showTeleportPulse;
    final boolean showPathPulse;
    final boolean showPathArrows;
    final boolean highlightRouteItem;
    final boolean showDirections;
    final int directionsSteps;
    final boolean overrideOverlayTransparency;
    final int overlayTransparency;
    // Display-only preferences; not part of the capture-replay override set. Compact: the steps
    // only, no header row (title, pin, ETA pill) and no step times. Custom font: RuneLite's font
    // editor replaces the native RuneScape faces.
    final boolean compactOverlay;
    final boolean useCustomOverlayFont;
    final FontType overlayFont;
    final boolean arrivalAutoDismiss;
    final int arrivalDismissSeconds;
    final int unreachableTargetDistance;
    final String unreachableText;

    private OverlaySettings(ShortestPathConfig config) {
        drawMap = override("drawMap", config.drawMap());
        drawMinimap = override("drawMinimap", config.drawMinimap());
        drawTiles = override("drawTiles", config.drawTiles());
        drawRecalculationRanges = override("drawRecalculationRanges", config.drawRecalculationRanges());
        showTransportInfo = override("showTransportInfo", config.showTransportInfo());
        showBankPickupInfo = override("showBankPickupInfo", config.showBankPickupInfo());

        colourPath = override("colourPath", config.colourPath());
        colourPathSailing = override("colourPathSailing", config.colourPathSailing());
        colourPathBlocked = override("colourPathBlocked", config.colourPathBlocked());
        colourPathCalculating = override("colourPathCalculating", config.colourPathCalculating());
        colourPathUnreachable = override("colourPathUnreachable", config.colourPathUnreachable());
        colourText = override("colourText", config.colourText());
        colourTeleportPulse = override("colourTeleportPulse", config.colourTeleportPulse());
        colourOverlayAccent = override("colourOverlayAccent", config.colourOverlayAccent());
        colourRouteItem = override("colourRouteItem", config.colourRouteItem());

        unreachableTargetDistance = override("unreachableTargetDistanceThreshold", config.unreachableTargetDistance());
        unreachableText = config.unreachableText();

        showTeleportPulse = override("showTeleportPulse", config.showTeleportPulse());
        showPathPulse = override("showPathPulse", config.showPathPulse());
        showPathArrows = override("showPathArrows", config.showPathArrows());
        highlightRouteItem = override("highlightRouteItem", config.highlightRouteItem());
        showDirections = override("showDirections", config.showDirections());
        directionsSteps = override("directionsSteps", config.directionsSteps());
        overrideOverlayTransparency = override("overrideOverlayTransparency", config.overrideOverlayTransparency());
        overlayTransparency = override("overlayTransparency", config.overlayTransparency());
        compactOverlay = config.compactOverlay();
        useCustomOverlayFont = config.useCustomOverlayFont();
        overlayFont = config.overlayFont();
        arrivalAutoDismiss = override("arrivalAutoDismiss", config.arrivalAutoDismiss());
        arrivalDismissSeconds = override("arrivalDismissSeconds", config.arrivalDismissSeconds());
    }

    /** A snapshot of the config as it stands, overrides applied. */
    static OverlaySettings from(ShortestPathConfig config) { return new OverlaySettings(config); }
}
