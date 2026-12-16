# Bahn mit D-Ticket

Android-App mit Startbildschirm-Widget: die nächsten Verbindungen zwischen zwei Bahnhöfen mit Verspätung, nur Nahverkehr (RE, RB, S- und U-Bahn, Tram, Bus). Ab Android 8.

## Installieren

1. `release/BahnMitDTicket.apk` auf dem Handy herunterladen und öffnen. Android fragt einmalig, ob der Browser oder Dateimanager Apps installieren darf.
2. App öffnen, Kontakt eintragen, beide Bahnhöfe wählen, speichern.
3. „Widget zum Startbildschirm hinzufügen“ antippen.

Das Widget zeigt in jeder Größe mindestens die nächsten drei Verbindungen, höher gezogen weitere. Jedes Widget kann über den Stift eine eigene Strecke bekommen. Das Widget lädt etwa alle 15 Minuten neu und sofort beim Tippen auf den Kreispfeil. Im Energiesparmodus kann es später werden.

## Verbindung anpinnen

Solange nichts angepinnt ist, zeigt das Widget auch die letzten zwei Abfahrten, damit sich der Zug anpinnen lässt, in dem man schon sitzt. Im niedrigen Widget blendet der Uhr-Knopf sie für fünf Minuten ein.

Die Nadel an einer Verbindung hält sie oben im Widget fest. Dort steht immer der nächste Schritt der Reise: Abfahrt, Ankunft zum Umsteigen, Weiterfahrt. Die Linie darunter ist an jedem Umstieg unterbrochen, Gefahrenes wird grau. Ist ein Anschluss nach jetzigem Stand weg, wird sein Punkt rot. Es lässt sich eine Fahrt anpinnen, sie gilt für alle Widgets und löst sich 15 Minuten nach der Ankunft.

## Details und DB Navigator

Ein Tipp auf eine Verbindung zeigt alle Züge, Gleise, Umstiege und Verspätungen. Von dort führen Knöpfe zur Suche im DB Navigator und auf bahn.de.

## Grenzen

- ICE, IC/EC, Nachtzüge, FlixTrain und Fernbusse werden aussortiert, auch einzelne IC-Züge, die für das Deutschlandticket freigegeben sind. Ob das Ticket auf jeder Fahrt gilt, prüft die App nicht.
- Ausgefallene Züge fehlen meist in der Liste, weil der Dienst Ersatzverbindungen berechnet.

## Daten

Fahrplan und Echtzeit: [Transitous](https://transitous.org/), [Quellen und Lizenzen](https://transitous.org/sources/). Der Dienst ist für nicht kommerzielle Open-Source-Projekte gedacht und verlangt in jeder Anfrage einen Kontakt: [Nutzungsregeln](https://transitous.org/api/). Strecke und Kontakt werden nur auf dem Gerät gespeichert und nur an Transitous gesendet.

Bahnhofsnummern in `assets/stations.txt`: DB InfraGO, [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), gekürzt aus den npm-Paketen `db-stations` und `db-hafas-stations`. Das zweite enthält auch Daten von [OpenStreetMap-Mitwirkenden](https://www.openstreetmap.org/copyright) (ODbL).

## Selbst bauen

`build.sh` nennt oben die nötigen Ubuntu-Pakete. Updates lassen sich nur über die installierte App legen, wenn sie mit demselben Schlüssel signiert sind. Der Schlüssel gehört nicht in dieses Repository.

## Lizenz

MIT, siehe `LICENSE`.
