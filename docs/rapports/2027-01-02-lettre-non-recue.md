# 2 janvier 2027 : la lettre de 10 h n'est pas arrivée

**Constat** : enveloppe visible dans Retrofutur depuis 8 h, mais aucune notification à 10 h, ni sur le téléphone ni sur l'ordinateur.

**Cause probable** (lue dans le code, pas confirmée par les journaux du téléphone) : à 10 h, l'application téléchargeait
l'édition avant de poster la notification. La mise à jour de 9 h 30 oblige à reprendre tout l'audio. Le délai de 20 secondes
n'interrompt pas un téléchargement bloquant : Android peut arrêter la tâche avant la notification.

**Correction** : la notification est postée d'abord ; le téléchargement est confié à WorkManager (A-131).

**À vérifier** : installer, puis regarder la lettre du lendemain à 10 h.
