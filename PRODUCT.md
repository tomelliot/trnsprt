# Product

<!-- impeccable:product-schema 1 -->

Source: the build brief. The brief delegates all design decisions and asks for no approval checkpoints, so this file was written from it without an interview. Items marked (assumed) are inferred.

## Platform

android

## Stack

Kotlin, Jetpack Compose, Material 3 components as a base, own design system. Mock-ups in HTML and CSS.

## Users

One person, the developer, who travels in Berlin fare zones A and B. They stand on a pavement or platform, often walking, phone in one hand, in daylight or at night (assumed). They know the network: line names and termini need no explanation.

## Product Purpose

Answer "when does my next U-Bahn, S-Bahn, tram or bus leave from here?" in about one second.

## Positioning

The whole Berlin AB timetable is on the device. The network only adds real-time data, so every screen has content in the first frame and still works in a tunnel.

## Capabilities and Constraints

- Home (favourites and nearby), Station, Search, a schematic network map, About, a departures widget and a shortcut widget.
- Real-time data comes from v6.vbb.transport.rest, a community proxy without an uptime guarantee.
- Out of scope: journey planning, street maps, notifications, vehicle tracking, tickets.
- Binding visual constraints: official line colours identify lines, Material Symbols Rounded icons only, no operator logos, no dynamic colour, minimal text, touch targets of 44 dp or more.

## Evidence on Hand

Real stations, lines and colours in `data/src/main/assets/transit.db`. Real API responses in `realtime/fixtures/`.

## Product Principles

1. The next departure is readable before anything else on the screen.
2. Never blank a number the app already has. Uncertainty marks the number, it does not remove it.
3. Colour belongs to the lines. Everything else is neutral.
4. State sits on the element it describes.
5. Speed wins over flourish.
