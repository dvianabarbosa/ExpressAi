# Dashboard actions

All actions resolve the owner, active assistant, thread and verified line in `DashboardTools.java:79`.
Changes check scope again under lock at `DashboardTools.java:129` and approvals at `DashboardTools.java:242`.
File inputs also use `OwnerFiles.java:56`. Template changes, sends and schedule writes look up templates
with `ListMessageTemplatesUseCase.list` on an exclusive WABA in `DashboardCampaigns.java:54`.
A question mark marks an optional upload. References are relative to
`backend/core-application/src/main/java/com/expressai/application/service/`.

| Action | Level | Operation | Ownership check |
| --- | --- | --- | --- |
| `contacts` | read | `BotContactsUseCase.list` | `DashboardReads.java:68` |
| `add_contact` | approval | `BotContactsUseCase.add` | `DashboardChanges.java:219` |
| `rename_contact` | approval | `BotContactsUseCase.update` | `DashboardChanges.java:230` |
| `mute_contact` | approval | `BotContactsUseCase.update` | `DashboardChanges.java:230` |
| `delete_contact` | approval | `BotContactsUseCase.delete` | `DashboardChanges.java:230` |
| `phone_sync` | approval | `BotContactsUseCase.setPhoneSync` | `DashboardTools.java:83` |
| `campaigns` | read | `GetBroadcastReportUseCase.list` | `GetBroadcastReportService.java:37` |
| `campaign_report` | read | `GetBroadcastReportUseCase.report` | `GetBroadcastReportService.java:43`, `DashboardReads.java:82` |
| `templates` | read | `ListMessageTemplatesUseCase.list` | `DashboardCampaigns.java:48` |
| `schedules` | read | `ManageAnnouncementSchedulesUseCase.list` | `DashboardReads.java:94` |
| `assets` | read | `BotAssetRepository.findAllByBotId` | `DashboardReads.java:185` |
| `catalog` | read | `BotAssetRepository.findCatalogByBotId` | `DashboardReads.java:180` |
| `products` | read | `CatalogProductsUseCase.list` | `DashboardCommerce.java:49` |
| `orders` | read | `ManageDailyManualOrdersUseCase.listForCurrentDay` | `DashboardReads.java:112` |
| `preorders` | read | `GetBatchPreorderStatusUseCase.get` | `GetBatchPreorderStatusService.java:45` |
| `surveys` | read | `ManageBotSurveyUseCase.list` | `ManageBotSurveyService.java:58` |
| `documents` | read | `ListBotDocumentsUseCase.list` | `ListBotDocumentsService.java:29` |
| `notes` | read | `KnowledgeEntryUseCase.list` | `DashboardReads.java:121` |
| `posts` | read | `InstagramPostRepository.findByBotId` | `DashboardReads.java:127` |
| `instagram_templates` | read | `InstagramTemplates`, `InstagramLabQuotas`, `InstagramPostRepository.countCreatedByOwnerSince` | `DashboardReads.java:136` |
| `plan_usage` | read | `GetAccountBillingUseCase.forUser` | `DashboardTools.java:83` |
| `subscribers` | read | `ConversationRepository.findOptedInForDailyReminder` | `DashboardReads.java:151` |
| `api_key_names` | approval | `ManageApiKeysUseCase.list` | `DashboardChanges.java:126` |
| `media` | read | `ConversationRepository.findById` | `DashboardReads.java:168` |
| `reply` | approval | `SendConversationReplyUseCase.send` | `DashboardChanges.java:137`, `DashboardReads.java:168` |
| `send_media` | approval | `FetchConversationMediaUseCase.fetch`, `SendConversationMediaUseCase.send` | `DashboardChanges.java:88`, `DashboardChanges.java:137` |
| `label` | approval | `UpdateConversationDisplayPhoneUseCase.update` | `DashboardChanges.java:137` |
| `marketing_opt_out` | approval | `UpdateConversationMarketingOptOutUseCase.update` | `DashboardChanges.java:137` |
| `delivered` | approval | `RecordCustomerPurchaseUseCase.record` | `DashboardChanges.java:137` |
| `reset_context` | approval | `ResetConversationContextUseCase.reset` | `DashboardChanges.java:137` |
| `replace_memory` | approval | `ReplaceCustomerMemoryUseCase.replace` | `DashboardChanges.java:137` |
| `clear_note` | approval | `DismissSupervisionUseCase.clearNote` | `DashboardChanges.java:137` |
| `clear_flag` | approval | `DismissSupervisionUseCase.clearFlag` | `DashboardChanges.java:137` |
| `hide_conversation` | approval | `HideConversationUseCase.hide` | `DashboardChanges.java:137` |
| `clear_conversations` | approval | `ClearBotConversationsUseCase.clearCustomers` | `DashboardChanges.java:112` |
| `check_catalog` | approval | `CheckCatalogWabaConnectionUseCase.check` | `DashboardCommerce.java:49`, `DashboardCommerce.java:168` |
| `delete_catalog` | approval | `DeleteBotCatalogUseCase.delete` | `DashboardCommerce.java:49`, `DashboardCommerce.java:168` |
| `create_product` | approval | `UploadCatalogItemUseCase.upload`, `CatalogProductsUseCase.create` | `DashboardCommerce.java:49`, `DashboardCommerce.java:211` |
| `update_product` | approval | `CatalogProductsUseCase.list`, `UploadCatalogItemUseCase.upload?`, `CatalogProductsUseCase.update` | `DashboardCommerce.java:41`, `DashboardCommerce.java:181` |
| `delete_product` | approval | `CatalogProductsUseCase.list`, `CatalogProductsUseCase.delete` | `DashboardCommerce.java:41`, `DashboardCommerce.java:181` |
| `upload_document` | approval | `UploadBotDocumentUseCase.upload` | `OwnerFiles.java:56`, `DashboardTools.java:83` |
| `delete_document` | approval | `DeleteBotDocumentUseCase.delete` | `DashboardCommerce.java:71` |
| `create_assistant` | approval | `CreateBotUseCase.createDraft` | `DashboardSettings.java:62`, `DashboardSettings.java:67` |
| `import_avatar` | approval | `SyncBotAvatarUseCase.importFromWhatsapp` | `SyncBotAvatarService.java:55` |
| `push_avatar` | approval | `SyncBotAvatarUseCase.pushToWhatsapp` | `SyncBotAvatarService.java:55` |
| `refresh_website` | approval | `RefreshWebsiteKnowledgeUseCase.refresh` | `RefreshWebsiteKnowledgeService.java:66` |
| `daily_reminder` | approval | `ConfigureDailyReminderUseCase.configure` | `ConfigureDailyReminderService.java:25`, `DashboardSettings.java:118` |
| `order_cutoff` | approval | `ConfigureOrderCutoffUseCase.configure` | `ConfigureOrderCutoffService.java:25` |
| `operating_hours` | approval | `ConfigureOperatingHoursUseCase.configure` | `ConfigureOperatingHoursService.java:26` |
| `batch_preorder` | approval | `ConfigureBatchPreorderUseCase.configure` | `ConfigureBatchPreorderService.java:30` |
| `referral_campaign` | approval | `ConfigureReferralCampaignUseCase.configure` | `ConfigureReferralCampaignService.java:26` |
| `voice_calls` | approval | `ConfigureVoiceCallsUseCase.configure` | `ConfigureVoiceCallsService.java:30` |
| `reapply_voicemail` | approval | `ProvisionVoicemailUseCase.reapply` | `ProvisionVoicemailService.java:72` |
| `add_order` | approval | `GetBatchPreorderStatusUseCase.get`, `ManageDailyManualOrdersUseCase.add` | `DashboardCommerce.java:100` |
| `delete_order` | approval | `ManageDailyManualOrdersUseCase.delete` | `DashboardCommerce.java:107` |
| `delete_assistant` | approval | `DeleteBotUseCase.delete` | `DeleteBotService.java:22`, `DashboardTools.java:247` |
| `disconnect_integration` | approval | `Integration.disconnect`, `IntegrationRepository.save` | `DashboardSettings.java:190` |
| `disable_imap` | approval | `Integration.disableImap`, `IntegrationRepository.save` | `DashboardSettings.java:190` |
| `inbound_relay` | approval | `ConfigureInboundRelayUseCase.setRelayOnly` | `ConfigureInboundRelayService.java:27` |
| `create_survey` | approval | `ManageBotSurveyUseCase.create` | `ManageBotSurveyService.java:135` |
| `update_survey` | approval | `ManageBotSurveyUseCase.update` | `DashboardCommerce.java:135` |
| `delete_survey` | approval | `ManageBotSurveyUseCase.delete` | `DashboardCommerce.java:135` |
| `edit_note` | approval | `KnowledgeEntryUseCase.update` | `DashboardCommerce.java:80` |
| `delete_note` | approval | `KnowledgeEntryUseCase.delete` | `DashboardCommerce.java:80` |
| `owner_emails` | approval | `OwnerThreadUseCase.chooseEmails` | `OwnerThreadService.java:184` |
| `create_schedule` | approval | `ManageAnnouncementSchedulesUseCase.create` | `DashboardCampaigns.java:92`, `DashboardCampaigns.java:179` |
| `update_schedule` | approval | `ManageAnnouncementSchedulesUseCase.update` | `DashboardCampaigns.java:82`, `DashboardCampaigns.java:179` |
| `delete_schedule` | approval | `ManageAnnouncementSchedulesUseCase.delete` | `DashboardCampaigns.java:82` |
| `send_campaign` | approval | `SendAnnouncementUseCase.run` | `DashboardCampaigns.java:179`, `SendAnnouncementService.java:86` |
| `delete_campaign` | approval | `DeleteBroadcastUseCase.delete` | `DashboardCampaigns.java:66` |
| `referral_code` | approval | `AssignReferralCodeUseCase.assign` | `DashboardSettings.java:215` |
| `send_referral_kit` | approval | `SendReferralKitUseCase.send` | `DashboardSettings.java:215`, `SendReferralKitService.java:71` |
| `disconnect_instagram` | approval | `DisconnectInstagramUseCase.disconnect` | `DisconnectInstagramService.java:26` |
| `create_post` | approval | `GenerateInstagramPostUseCase.generate` | `DashboardInstagram.java:45` |
| `edit_post` | approval | `EditInstagramPostUseCase.edit` | `DashboardInstagram.java:56` |
| `publish_post` | approval | `InstagramPostRepository.claimForPublishing`, `PublishInstagramLabPostService.publishClaimed` | `DashboardInstagram.java:56` |
| `schedule_post` | approval | `ScheduleInstagramPostUseCase.schedule` | `DashboardInstagram.java:56` |
| `cancel_post` | approval | `ScheduleInstagramPostUseCase.cancel` | `DashboardInstagram.java:56` |
| `retry_post` | approval | `RetryInstagramGenerationUseCase.retry` | `DashboardInstagram.java:56` |
| `delete_post` | approval | `DeleteInstagramPostUseCase.delete` | `DashboardInstagram.java:56` |
| `replace_image` | approval | `ReplaceInstagramPostImageUseCase.replace` | `DashboardInstagram.java:56` |
| `replace_photo` | approval | `ReplaceSlidePhotoUseCase.replace` | `DashboardInstagram.java:56` |
| `regenerate_photo` | approval | `RegenerateSlidePhotoUseCase.regenerate` | `DashboardInstagram.java:56` |
| `regenerate_design` | approval | `RegenerateSlideDesignUseCase.regenerate` | `DashboardInstagram.java:56` |
| `revoke_key` | approval | `ManageApiKeysUseCase.list`, `ManageApiKeysUseCase.revoke` | `DashboardSettings.java:200` |
| `create_template` | approval | `UploadTemplateHeaderImageUseCase.upload?`, `CreateMessageTemplateUseCase.create` | `DashboardCampaigns.java:48`, `DashboardCampaigns.java:97` |
| `edit_template` | approval | `UploadTemplateHeaderImageUseCase.upload?`, `EditMessageTemplateUseCase.edit` | `DashboardCampaigns.java:48`, `DashboardCampaigns.java:97` |
| `delete_template` | approval | `DeleteMessageTemplateUseCase.delete` | `DashboardCampaigns.java:48`, `DashboardCampaigns.java:97` |
| `disconnect_whatsapp` | approval | `DisconnectWhatsappNumberUseCase.disconnect` | `DisconnectWhatsappNumberService.java:44` |
