// ==================== US DRIVE PANEL - APPS SCRIPT BRIDGE ====================
// 1. Open https://script.google.com -> New Project -> Paste this entire code.
// 2. Change SECRET_KEY below to your own secret password.
// 3. Click Deploy -> New deployment -> Web app -> Execute as: Me -> Who has access: Anyone -> Deploy.
// 4. Copy the Web App URL and paste URL + Secret Key into US Drive Panel (Apps Script Mode).
// (Optional: For true Permanent Delete & Empty Trash, click "+" next to Services -> Add "Drive API".)

var SECRET_KEY = "CHANGE_THIS_PASSWORD";

function doGet(e) {
  return jsonOut({ ok: true, message: "US Drive Panel Bridge is active." });
}

function doPost(e) {
  try {
    var raw = (e && e.postData && e.postData.contents) ? e.postData.contents : "{}";
    var req = JSON.parse(raw);
    if (!req || req.secret !== SECRET_KEY) {
      return jsonOut({ ok: false, error: "Invalid Secret Password" });
    }
    var action = req.action || "";

    if (action === "info") {
      var email = "";
      try { email = Session.getEffectiveUser().getEmail() || ""; } catch (err) {}
      var used = 0;
      var limit = 0;
      try { used = DriveApp.getStorageUsed(); } catch (err) {}
      try { limit = DriveApp.getStorageLimit(); } catch (err) {}
      return jsonOut({
        ok: true,
        email: email,
        name: email ? email.split("@")[0] : "Google Drive User",
        used: used,
        limit: limit
      });
    }

    if (action === "list") {
      var folderId = req.folderId || "root";
      var folder = (folderId === "root") ? DriveApp.getRootFolder() : DriveApp.getFolderById(folderId);
      var items = [];

      var subFolders = folder.getFolders();
      while (subFolders.hasNext()) {
        var f = subFolders.next();
        if (f.isTrashed()) continue;
        var fPub = false;
        try {
          var acc = f.getSharingAccess();
          fPub = (acc === DriveApp.Access.ANYONE || acc === DriveApp.Access.ANYONE_WITH_LINK);
        } catch (err) {}
        items.push({
          id: f.getId(),
          name: f.getName(),
          mimeType: "application/vnd.google-apps.folder",
          size: 0,
          modifiedTime: f.getLastUpdated().toISOString(),
          isFolder: true,
          isPublic: fPub
        });
      }

      var files = folder.getFiles();
      while (files.hasNext()) {
        var fl = files.next();
        if (fl.isTrashed()) continue;
        var pub = false;
        try {
          var acc2 = fl.getSharingAccess();
          pub = (acc2 === DriveApp.Access.ANYONE || acc2 === DriveApp.Access.ANYONE_WITH_LINK);
        } catch (err) {}
        items.push({
          id: fl.getId(),
          name: fl.getName(),
          mimeType: fl.getMimeType() || "application/octet-stream",
          size: fl.getSize(),
          modifiedTime: fl.getLastUpdated().toISOString(),
          isFolder: false,
          isPublic: pub
        });
      }
      return jsonOut({ ok: true, files: items });
    }

    if (action === "list_trash") {
      var trashed = [];
      var tFolders = DriveApp.getTrashedFolders();
      while (tFolders.hasNext()) {
        var tf = tFolders.next();
        trashed.push({
          id: tf.getId(),
          name: tf.getName(),
          mimeType: "application/vnd.google-apps.folder",
          size: 0,
          modifiedTime: tf.getLastUpdated().toISOString(),
          isFolder: true,
          isPublic: false
        });
      }
      var tFiles = DriveApp.getTrashedFiles();
      while (tFiles.hasNext()) {
        var tfl = tFiles.next();
        trashed.push({
          id: tfl.getId(),
          name: tfl.getName(),
          mimeType: tfl.getMimeType() || "application/octet-stream",
          size: tfl.getSize(),
          modifiedTime: tfl.getLastUpdated().toISOString(),
          isFolder: false,
          isPublic: false
        });
      }
      return jsonOut({ ok: true, files: trashed });
    }

    if (action === "create_folder") {
      var parentId = req.parentId || "root";
      var name = (req.name || "").trim();
      if (!name) return jsonOut({ ok: false, error: "Folder name required" });
      var parent = (parentId === "root") ? DriveApp.getRootFolder() : DriveApp.getFolderById(parentId);
      var created = parent.createFolder(name);
      return jsonOut({ ok: true, id: created.getId(), name: created.getName() });
    }

    if (action === "upload") {
      var pId = req.parentId || "root";
      var fName = (req.name || "file.bin").trim();
      var mime = req.mimeType || "application/octet-stream";
      var b64 = req.contentBase64 || "";
      var bytes = Utilities.base64Decode(b64);
      var blob = Utilities.newBlob(bytes, mime, fName);
      var dest = (pId === "root") ? DriveApp.getRootFolder() : DriveApp.getFolderById(pId);
      var newFile = dest.createFile(blob);
      return jsonOut({ ok: true, id: newFile.getId(), name: newFile.getName(), size: newFile.getSize() });
    }

    if (action === "download") {
      var dlFile = DriveApp.getFileById(req.fileId);
      var dlSize = dlFile.getSize();
      if (dlSize > 25 * 1024 * 1024) {
        return jsonOut({
          ok: false,
          tooLarge: true,
          error: "File is larger than 25 MB for Apps Script. Make it Public or use Official Drive API mode."
        });
      }
      var blob2 = dlFile.getBlob();
      var outB64 = Utilities.base64Encode(blob2.getBytes());
      return jsonOut({
        ok: true,
        name: dlFile.getName(),
        mimeType: blob2.getContentType(),
        contentBase64: outB64
      });
    }

    if (action === "rename") {
      var newName = (req.newName || "").trim();
      if (!newName) return jsonOut({ ok: false, error: "New name required" });
      if (req.isFolder) {
        DriveApp.getFolderById(req.fileId).setName(newName);
      } else {
        DriveApp.getFileById(req.fileId).setName(newName);
      }
      return jsonOut({ ok: true });
    }

    if (action === "set_public") {
      var makePub = !!req.isPublic;
      var target = req.isFolder ? DriveApp.getFolderById(req.fileId) : DriveApp.getFileById(req.fileId);
      if (makePub) {
        target.setSharing(DriveApp.Access.ANYONE_WITH_LINK, DriveApp.Permission.VIEW);
      } else {
        target.setSharing(DriveApp.Access.PRIVATE, DriveApp.Permission.NONE);
      }
      return jsonOut({ ok: true, isPublic: makePub });
    }

    if (action === "trash") {
      var trObj = req.isFolder ? DriveApp.getFolderById(req.fileId) : DriveApp.getFileById(req.fileId);
      trObj.setTrashed(true);
      return jsonOut({ ok: true });
    }

    if (action === "restore") {
      var rsObj = req.isFolder ? DriveApp.getFolderById(req.fileId) : DriveApp.getFileById(req.fileId);
      rsObj.setTrashed(false);
      return jsonOut({ ok: true });
    }

    if (action === "delete_permanent") {
      try {
        if (typeof Drive !== "undefined" && Drive.Files && Drive.Files.remove) {
          Drive.Files.remove(req.fileId);
          return jsonOut({ ok: true, permanent: true });
        }
      } catch (permErr) {}
      var dObj = req.isFolder ? DriveApp.getFolderById(req.fileId) : DriveApp.getFileById(req.fileId);
      dObj.setTrashed(true);
      return jsonOut({ ok: true, permanent: false });
    }

    if (action === "empty_trash") {
      try {
        if (typeof Drive !== "undefined" && Drive.Files && Drive.Files.emptyTrash) {
          Drive.Files.emptyTrash();
          return jsonOut({ ok: true, emptied: true });
        }
      } catch (eErr) {}
      return jsonOut({
        ok: false,
        error: "Enable Drive API Service in Apps Script (+ Services -> Drive API) for Empty Trash, or use Official Drive API mode."
      });
    }

    return jsonOut({ ok: false, error: "Unknown action: " + action });
  } catch (ex) {
    return jsonOut({ ok: false, error: ex.toString() });
  }
}

function jsonOut(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
