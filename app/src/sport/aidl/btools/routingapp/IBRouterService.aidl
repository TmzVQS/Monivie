// Interface publique de l'appli BRouter (calcul d'itinéraire hors ligne, libre, F-Droid / Google Play)
package btools.routingapp;

interface IBRouterService {
    String getTrackFromParams(in Bundle params);
}
