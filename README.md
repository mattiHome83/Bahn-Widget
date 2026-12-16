# Bahn mit D-Ticket

Android-App mit Startbildschirm-Widget: die nächsten Verbindungen zwischen zwei Bahnhöfen mit Verspätung, nur Nahverkehr (RE, RB, S- und U-Bahn, Tram, Bus). Ab Android 8.

## Installieren

1. `release/BahnMitDTicket.apk` auf dem Handy herunterladen und öffnen. Android fragt einmalig, ob der Browser oder Dateimanager Apps installieren darf.
2. App öffnen, Kontakt eintragen, beide Bahnhöfe wählen, speichern.
3. „Widget zum Startbildschirm hinzufügen“ antippen.

Das Widget zeigt in jeder Größe mindestens die nächsten drei Verbindungen, höher gezogen weitere. Jedes Widget kann über den Stift eine eigene Strecke bekommen. Das Widget lädt etwa alle 15 Minuten neu und sofort beim Tippen auf den Kreispfeil. Im Energiesparmodus kann es später werden.

## Sprung in den DB Navigator

Ein Tipp auf eine Verbindung öffnet im DB Navigator die Suche mit Start, Ziel, Abfahrtszeit und D-Ticket-Filter. Ohne DB Navigator öffnet sich bahn.de im Browser. Direkt auf die Detailseite einer Verbindung zu springen geht nicht, weil dafür eine Kennung nötig ist, die nur die DB vergibt.

## Grenzen

- ICE, IC/EC, Nachtzüge, FlixTrain und Fernbusse werden aussortiert, auch einzelne IC-Züge, die für das Deutschlandticket freigegeben sind. Ob das Ticket auf jeder Fahrt gilt, prüft die App nicht.
- Ausgefallene Züge fehlen meist in der Liste, weil der Dienst Ersatzverbindungen berechnet.

## Daten

Fahrplan und Echtzeit: [Transitous](https://transitous.org/), [Quellen und Lizenzen](https://transitous.org/sources/). Der Dienst ist für nicht kommerzielle Open-Source-Projekte gedacht und verlangt in jeder Anfrage einen Kontakt: [Nutzungsregeln](https://transitous.org/api/). Strecke und Kontakt werden nur auf dem Gerät gespeichert und nur an Transitous gesendet.

## Selbst bauen

`build.sh` nennt oben die nötigen Ubuntu-Pakete. Updates lassen sich nur über die installierte App legen, wenn sie mit demselben Schlüssel signiert sind. Der Schlüssel gehört nicht in dieses Repository.

## Lizenz

MIT, siehe `LICENSE`.
