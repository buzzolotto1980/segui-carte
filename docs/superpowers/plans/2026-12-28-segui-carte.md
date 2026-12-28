# Segui Carte Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans. Esecuzione nativa in sessione.

**Goal:** app Android che segue i prezzi CardTrader con notifiche e widget.
**Architecture:** logica pura (`Pricing.kt`) separata da rete (`CardTraderApi`), dati (`Store`, SQLite) e coordinamento (`PriceChecker`). Worker, interfaccia e widget usano solo questi.
**Tech Stack:** Kotlin, Jetpack Compose, WorkManager, SQLite, RemoteViews, Robolectric.
**Spec:** `docs/superpowers/specs/2026-12-28-segui-carte-design.md`

## Global Constraints
minSdk 26, compileSdk/targetSdk 36; testi in italiano; soglia predefinita 5%; intervallo 1 ora; codice mai nei log, nel repository o nei backup.

## Review Focus
- Tutte le offerte scartate dai filtri → non disponibile, base conservata.
- 429 → un nuovo tentativo dopo attesa, poi errore senza toccare i dati.
- Carta rimossa durante il controllo → nessuna riga o notifica residua.
- Rialzi piccoli e ripetuti → la soglia si misura sull'ultimo avviso, non sull'ultimo controllo.
- Prezzo che torna dopo un'assenza → confronto con la base precedente.

## Tasks
- [x] 1. `Pricing.kt`: `cheapest(offers, watch)`, `evaluate(watch, offer)`, `change(history, now)`. Test: `PricingTest`.
- [x] 2. `CardTraderApi`: giochi, edizioni, carte, offerte, verifica codice. Test con server HTTP locale: `CardTraderApiTest`.
- [x] 3. `Store` + `PriceChecker`. Test: `PriceCheckerTest`.
- [x] 4. `PriceWorker`, notifiche, widget. Test: `WidgetTest`.
- [x] 5. Interfaccia Compose. Verifica: schermate generate con Roborazzi.
- [x] 6. APK firmato, README, verifica sui dati reali.
