# 2 janvier 2027 : la lettre de 10 h n'est pas arrivée

**Constat** : enveloppe visible dans Retrofutur depuis 8 h, mais aucune notification à 10 h, ni sur le téléphone ni sur l'ordinateur.

**Cause** (confirmée par les journaux du téléphone) : à 10 h, l'application téléchargeait l'édition avant de poster
la notification. L'alarme s'est bien déclenchée à 10:00:00, puis Android a arrêté l'application à 10:01:03 (« bg anr » sur
`ACTION_LETTER`), avant la notification. Le délai de 20 secondes n'interrompt pas un téléchargement bloquant ; la mise à jour
de 9 h 30, qui oblige à reprendre l'audio, explique sans doute sa durée.

**Correction** : la notification est postée d'abord ; le téléchargement est confié à WorkManager (A-131).

**Installation** : le 2 janvier à 13 h 22, par-dessus la version du 1er janvier, réglages et votes inchangés.

**À vérifier** : la lettre du 3 janvier à 10 h (alarme programmée).
