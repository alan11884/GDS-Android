package com.gds.movil

// Commit the server ID before sending the first photo. A retry resumes the remaining events.
internal suspend fun sendSurveyPhotos(
    draft: SurveyDraft121,
    create: suspend () -> Long,
    send: suspend (Long, DraftPhoto) -> Unit,
    checkpoint: (SurveyDraft121) -> Unit,
    remove: (DraftPhoto) -> Unit
): OpReceipt09 {
    val id = draft.serverId ?: create()
    require(id > 0)
    var pending = draft.copy(serverId = id)
    if (draft.serverId == null) checkpoint(pending)
    for (photo in draft.photos.orEmpty()) {
        send(id, photo)
        pending = pending.copy(photos = pending.photos.orEmpty().drop(1))
        checkpoint(pending)
        remove(photo)
    }
    return OpReceipt09("ok", id)
}
