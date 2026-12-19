# Bahn mit D-Ticket

Android-App mit Startbildschirm-Widget: die nächsten Verbindungen zwischen zwei Bahnhöfen mit Verspätung, nur Nahverkehr (RE, RB, S- und U-Bahn, Tram, Bus). Ab Android 8.

## Installieren

1. `release/BahnMitDTicket.apk` auf dem Handy herunterladen und öffnen. Android fragt einmalig, ob der Browser oder Dateimanager Apps installieren darf.
2. App öffnen, Kontakt eintragen, beide Bahnhöfe wählen, speichern.
3. „Widget zum Startbildschirm hinzufügen“ antippen.

Das Widget zeigt die nächsten drei Verbindungen. „<“ und „>“ oben rechts blättern jeweils um drei zurück oder weiter und laden bei Bedarf nach. Nach zehn Minuten oder beim Neuladen springt es zurück zu jetzt. Ein Tipp auf die Strecke öffnet die App, dort lassen sich Bahnhöfe und Richtung ändern, je Widget eigene. Ein Tipp auf die Uhrzeit rechts oben lädt neu, sonst geschieht das etwa alle 15 Minuten, im Energiesparmodus später.

## Zweite App: München mit D-Ticket

`release/MuenchenMitDTicket.apk` ist eine eigene App, sie läuft neben der ersten. Ziel kann dort jede Haltestelle von S-Bahn, U-Bahn, Tram oder Bus sein, die Verbindung reicht vom Startbahnhof bis dorthin. „Ab Hbf“ im Widget zeigt nur die Weiterfahrt ab München Hbf. Ist ein Zug angepinnt, zählt sie ab dessen erwarteter Ankunft, auch bei Verspätung und auch ab Pasing oder Ost, wenn dort umgestiegen wird. Beide Apps entstehen aus demselben Code, die Unterschiede liegen in `muenchen/`. Bauen: `./build.sh muenchen`.

## Linie und Umstiege

Unter jeder Verbindung steht eine Linie, ein Stück je Fahrt, so lang wie ihre Dauer. Dazwischen steht die Umstiegszeit nach jetzigem Stand: rot unter 5 Minuten, gelb von 5 bis 10, sonst grau, „verpasst“ bei nicht erreichbarem Anschluss. Unterwegs fährt ein Symbol für Bahn, U-Bahn, Tram oder Bus mit. Die Position ist aus Abfahrt, Ankunft und Verspätung berechnet, nicht per GPS.

Neben der Abfahrt steht die Verspätung. „+0“ in Grün heißt pünktlich laut Echtzeit, ohne Echtzeitdaten bleibt die Stelle leer.

## Verbindung anpinnen

Die Nadel in der App-Liste oder der Knopf in den Details hält eine Verbindung oben im Widget fest. Dort steht immer der nächste Schritt der Reise: Abfahrt, Ankunft zum Umsteigen, Weiterfahrt. Es lässt sich eine Fahrt anpinnen, sie gilt für alle Widgets und löst sich 15 Minuten nach der Ankunft.

## Details und DB Navigator

Ein Tipp auf eine Verbindung zeigt alle Züge, Gleise, Umstiege und Verspätungen. Von dort führen Knöpfe zur Suche im DB Navigator und auf bahn.de. Dafür sucht die App dieselbe Fahrt bei der DB und lässt sich einen Teilen-Link ausstellen, wie ihn der DB Navigator selbst erzeugt. Diese Adressen der DB sind nicht dokumentiert und können sich ändern. Klappt das nicht, startet die App ihn einfach und legt Start, Ziel und Uhrzeit in die Zwischenablage.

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
