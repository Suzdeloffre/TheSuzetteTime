# Sécurité

- Le lecteur n'écoute que sur `127.0.0.1` du serveur ; Tailscale le rend joignable en HTTPS par les appareils de
  l'utilisatrice seulement. Un jeton est demandé en plus.
- Le jeton de The Suzette Time reste sur le serveur, dans `secrets/` (droits 700). Il n'est jamais envoyé ailleurs, même
  en cas de redirection.
- Conteneur : utilisateur ordinaire, disque en lecture seule, aucune capacité, 256 Mo au plus, réseau à part.
- **Limites connues** : la prise de son de la session donne accès à toutes ses sorties et entrées audio (les cartes son du
  serveur sont ignorées par WirePlumber, il n'y a donc pas de micro). Le conteneur peut joindre Internet et le réseau
  local : il en a besoin pour télécharger la radio.
