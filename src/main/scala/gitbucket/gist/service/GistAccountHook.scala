package gitbucket.gist.service

import gitbucket.core.plugin.AccountHookV2
import gitbucket.gist.model.Profile._
import gitbucket.gist.model.Profile.profile.blockingApi._
import gitbucket.gist.util.Configurations._
import org.apache.commons.io.FileUtils

import java.io.File

class GistAccountHook extends AccountHookV2 {

  // GIST.USER_NAME, GIST_COMMENT.USER_NAME and GIST_COMMENT.COMMENTED_USER_NAME follow the rename by their foreign keys
  // (ON UPDATE CASCADE). GIST.ORIGIN_USER_NAME has no foreign key, and the gist repositories are directories named
  // after the user.
  override def renamed(accountId: Long, oldUserName: String, newUserName: String)(implicit session: Session): Unit = {
    Gists.filter(_.originUserName === oldUserName.bind).map(_.originUserName).update(newUserName)

    val oldDir = new File(GistRepoDir, oldUserName)
    if (oldDir.isDirectory) {
      FileUtils.moveDirectory(oldDir, new File(GistRepoDir, newUserName))
    }
  }

}
