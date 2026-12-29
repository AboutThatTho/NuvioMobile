package com.liskovsoft.mediaserviceinterfaces;

public interface ServiceManager {
    SignInService getSignInService();
    RemoteControlService getRemoteControlService();
    ContentService getContentService();
    MediaItemService getMediaItemService();
    LiveChatService getLiveChatService();
    CommentsService getCommentsService();
    NotificationsService getNotificationsService();
    ChannelGroupService getChannelGroupService();
    void invalidateCache();
    void invalidateFormatCache();
    void warmUpCacheIfNeeded();
    /** Whether the client a lookup starts with has its token and its player scripts: without them its first answer takes seconds. */
    boolean isWarmedUp();
    void switchNextClient();
    void switchNextClientNow();
    /**
     * Starts the lookup of a video's streams. plainStreams: for a player that can't play SABR, the clients that answer with plain
     * DASH are asked first. tvFirst: a TV client is asked first, whichever worked last.
     */
    void beginLookup(boolean plainStreams, boolean tvFirst);
    /** Nobody waits for this video's streams any more: its request to YouTube ends and no other client is asked, so the next lookup can start. */
    void stopLookup(String videoId);
    void switchNextSubsFormat();
    void reloadPlayerResponse(String videoId, String reloadPlaybackToken);
    void allowRestrictedVideos(boolean allow);
}
