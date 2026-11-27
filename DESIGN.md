---
version: alpha
name: iMindMap 10 Mod v5
description: Native Java desktop controls for keyboard commands and ordered map printing
omitted:
  - section: colors
    reason: Colors are inherited from the running Swing LookAndFeel, owned by iMindMap
  - section: typography
    reason: Fonts are inherited from Swing UIManager and the application locale
  - section: rounded
    reason: Control geometry belongs to the existing Swing LookAndFeel
spacing:
  dialog-inset: 16px
  content-gap: 10px
components:
  button: {}
  select: {}
  dialog: {}
---

# iMindMap 10 Mod

## Overview

Product register: a small extension of an existing Windows Java mind-map editor. The user's Italian request owns the scope: F8 cleanup, Alt+Enter fit, ordered PDF export of open files, and reachable new-map controls in a narrow window. No separate brand or visual redesign. The characteristic element is the explicit PDF page number beside each open map, reflecting the order the user controls.

## Colors

Model B: Swing UIManager / the host LookAndFeel is the canonical runtime theme. Buttons, fields, tables, scrollbars, selection and keyboard focus inherit it. No custom palette is introduced.

## Typography

Use the host's font metrics and fallback fonts. Italian is the extension's language, as explicitly established by the user conversation. Native PDF titles preserve the map names.

## Layout

Agent.showExport uses the documented 16 px insets and 10 px body gaps. The dialog is resizable and bounded by the owner's monitor. JTable owns list scrolling. The outer card container is wrapped in a JScrollPane; individual native cards MUST remain direct children of the original CardLayout so visibility and componentShown lifecycle remain native. This fixes the blank NewTab regression in v1. This is scrolling, not a responsive redesign. The existing file menu owns navigation. The PDF command reuses FileMenuSidebarMenuItem for matching typography, alignment and menu selection.

The New screen uses a compact action strip when its normal content exceeds the available width or height. Standard Swing buttons retain keyboard access, mirror the active view's enabled state and call the existing actions. At very small widths the actions stack. The scroll panes expose the remaining settings.

The launcher reads scala-ui.txt (1.0–3.0). Bootstrap registers UiScaleTransformer before UI classes load. Pixel constants contributing to dimensions, icons, fonts and geometry in selected host UI packages are multiplied, including the quick-action bitmap dimensions. Model, editor and print packages are excluded. UiDefaults scales LookAndFeel font and dimension defaults once, including theme changes. Windows owns caption, resize, maximize and Snap when barra-windows.txt is true. The app's regular shutdown action owns handling of open maps.

## Elevation & Depth

Native modal JDialog with host LookAndFeel. No decorative shadows or animations.

## Shapes

Host-native control geometry.

## Components

Canonical owners: JTable checkbox cells for selection, JComboBox for single selection, JSpinner for margins, JButton for actions, JDialog/JOptionPane for dialogs and feedback, the native Windows FileDialog (java.awt.FileDialog) for file and destination selection, JScrollPane for overflow. Native popups are intentional on this Java desktop surface. Focus, disabled, pressed and selected states are provided by these primitives. No browser primitives or CSS are applicable.

Export starts only after destination selection and any overwrite confirmation. Controls disable while writing; the fixed status region reports progress, cancellation and completion. Escape closes the idle dialog or requests cancellation while busy. Export uses a modal snapshot of current open editors. Unsupported views are explicitly labeled and cannot be selected.

## Do's and Don'ts

- Keep the original editor and license behavior.
- Keep all commands reachable through keyboard and scrolling.
- Do not silently drop a selected map on error.
- Do not claim live UI verification from headless rendering tests.
