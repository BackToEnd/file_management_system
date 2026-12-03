***
**Disclaimer!**
This tool is still in a relatively early Alpha stage. There are currently no releases available for regular users. Main is functional again; not much left until the first release will be available!
**When will there be a release to download?**
As soon as I've had the chance to implement a small number of core features I consider essential to the functionality of this app, and have had the chance to test whether the releases work as intended on devices that never had Java installed. Progress until first release:
- [x] Scan-import works as intended
- [x] Overview tree building is functional
- [ ] Overview tree is sorted properly instead of relying on sorted DB output
- [ ] Users can define scan location settings on scan-import
- [ ] Users can edit scanned files and directories by selecting them from the overview
- [ ] Basic filters based on existing metadata types
***
# What Is This?
Simply put, this tool is a "file management system". It was made specifically to improve working with related directories and files across multiple disks, drives, and parent directories, to allow users working with such file structures to easily manage and maintain their folder structure.
That is just one potential use case of this tool though; if you're looking to improve your file management in any way, or want to keep track of files or archives, you might be able to benefit from this tool.
**User-friendly technical details:**
This application was written entirely in Java code and runs solely on your own device. Any archives you parse through the app is stored in an SQLite database, which exists only on your own device as well. No data is ever leaving your device.
Also, this app does not do anything to your actual files and folders. It does not rename, move, or delete anything. Instead, it saves a list of directories and files you select into a database, and applies things like metadata, links, or display names only to the database records. Your existing folders and files will not be touched.
**What does it do?**
The full list of features can be found in the road map below, where I'm checking off every feature that is already included in the latest commits. All features included in a release are listed in the release description, together with the change log.
But as for the core concept behind this app - I had a couple specific things in mind when I started working on this project.
- A clean, easy-to-navigate overview of various different directories side by side, even if they are contained within different parent directories
- A way to organize files and folders beyond a folder structure, with additional context - like a display name or metadata tags
- A way to view all files and folders that match a specific description, even though they are contained within different directories
- One centralized tool to handle file management coherently, so I can structure my folders by what logically makes sense, not what thematically belongs together
**How do I use it?**
What I want to provide to users is a versatile file management system that is detached from your existing folders, allowing you to keep your folders exactly as they are while also tagging, searching, and sorting them however you like.
You begin by downloading and installing/extracting a release and opening the app. Then, you can browse directories on your device and load their content into the overview display, from where you can apply filters to displayed results, and metadata to existing files and directories.
I have, in this context, mentioned the word "metadata". You may know that things like photos have image metadata - information about the camera that took the photo, when it was created, its resolution, and so on. Metadata provides context about other data, without interfering with the actual data itself. With this app, you can apply custom metadata to any directories and files you parse. And I mean "custom" literally. Metadata you can add consists of two parts; name, and content. The name defines what the content is supposed to represent - for example, an author, a programming language, a generic tag, a deadline, or perhaps a personal rating. The content then describes an aspect of the data the metadata is applied to. For example, "Author: Rogue049" or "Programming Language: Java". You can define what metadata is supposed to represent yourself; I'm not giving you any framework or limits.
Every feature in the app is pretty self-explanatory or contains an informative description of some sort - from importing a directory to creating complex metadata templates and rules. Any feature I have implemented should be understandable at first glance. If this is not the case, absolutely do let me know and I'll fix that right away.
# Road Map
Here is a full list of concrete features I have planned for this application. Some of them are pretty broad and basic, others a bit more edge-case-specific. All completed features will be moved to the top of this list. If you have any other suggestions or ideas, feel free to reach out; I'll try to implement as many suggestions as I can.
#### Core Features:
- [x] Opening and parsing directory paths from your device, and writing the retrieved information into a database for storage
- [x] Displaying all stored information in a simplistic overview that is easy to navigate and understand
- [ ] Automatically rescanning directories at app launch to detect changes in folder structure, and notify the user that files or directories have been moved or deleted
- [ ] Recursively scan not only the direct content of a selected directory, but also browse the content of its sub-folders
- [ ] Manually disable scanned paths you no longer want to work with from the database, and fully delete them
- [ ] Opening file explorers to any scanned item from inside the application
- [ ] Persistent settings: currently, settings such as language selection are session-based and will disappear once you close the app. This feature introduces a settings file that allows you to customize things like default language once, and have them all apply each time you open the app.
**Metadata:**
- [ ] Adding custom metadata such as tags to any discovered files, and filtering displayed items by metadata
- [ ] Allow parent directories to define what metadata children can have, and define default values for children metadata
- [ ] Proper metadata templates: let the parent directory define what metadata types every child item should automatically have, and save time manually selecting everything while editing the child item
- [ ] Various different metadata types: yeah, a regular String word probably suffices, but how about dates, booleans, integers, float-point numbers, or even linking together otherwise completely unrelated files?
**Filters:**
- [ ] Search, filter, and sort all scanned directories by any given parameters - parent path, metadata, file name, etc.
- [ ] Advanced filter, search, and sort options, possibly also including a "query builder"
- [ ] Collections: save filter combinations as filter presets (Collections), to be able to instantly show only items matching all conditions without having to manually select all conditions first. Define them once, reuse them indefinitely!
#### Additional Ideas:
**Generic Improvements:**
- [ ] Duplicate file detection: the application can guess when a newly found directory or file is potentially a duplicate of an existing item, saving you the trouble from manually dealing with renamed items
- [ ] Bulk metadata application: select multiple scanned items, define what metadata to apply to all, and let the application do everything in the background while you can do more useful things, instead of having to add metadata to 40 items by hand, one by one
- [ ] More complex metadata assignment rule systems: assign specific metadata to items based on file type, size, last modified date, what drive they are stored in, etc.
- [ ] Previewing supported files - such as PDFs and various image formats - directly inside this application
- [ ] Proper graph visualization of scanned directories: replace the tree table view display with something more aesthetically pleasing, such as an Obsidian-style graph view, or a proper hierarchy tree structure with zoom and panning support
**Proper File Interactions:**
- [ ] Storage analytics tools: display statistics about scanned directories, such as folder size, file counts, file extensions/files... possibly also with a nice visual display
- [ ] Performing actual file operations: copying, moving, renaming, and deleting actual files on your system - the core features of this app would still work without touching your actual files though
- [ ] Inspecting the content of ZIP archives, extracting ZIP archives, possibly also renaming contents of ZIP archives
- [ ] Complex file operation pipelines: define chains of file operations (rename, copy, move, create new directory, delete, etc) and apply them to any target. For example: On directory X, first append suffix "(PENDING REVIEW)" to all children, then copy all children into directory Y.
**Specific Edge Cases:**
- [ ] Work spaces: similar to Collections, but via dedicated workspace metadata rather than tags and other filters - group together any files that belong to one specific work space; organize work projects and personal files within the same app, but across different workspaces
- [ ] Importing and exporting organization schemes such as metadata templates, categories, saved queries, workspaces, etc.
- [ ] Digital art library: organize digital art projects with image previews
- [ ] Git integration: introduces version control features through Git; for example, automated fetching, committing, pushing of project files, being notified if changes were made to origin files, viewing which scanned directories and files belong to what repo, branch, or worktree
- [ ] Natural language search: LLM integration as an addition to the visual query builder, allowing you to search for keywords instead of configuring the query through filter options and drop-downs. This feature would be entirely optional, and none of your personal files or any scanned information would ever leave your device - only a list of metadata types you've defined, and the prompt you type
- [ ] Prism launcher integration (or my own implementation of launching Minecraft if I can figure out how to do that): One of the reasons why I started working on this tool was because I wanted to bring order into my Minecraft Parkour map archive. And while being able to tag my maps as "Parkour" or "Puzzle" and then sort by which maps can be played together with a friend is pretty neat, being able to jump straight into the correct game version with one click would definitely be way more convenient
# Some Notes On The Development
Not only is this my first ever JavaFX desktop app - it's also my first ever complex Java project. I've been having a lot of fun working on this project, and I am intending to keep working on and improving this app in the future to the best of my ability.
However, I *am* working on this app entirely by myself, so updates and new features may take some time to be implemented.
Still, if you have any questions, feature requests, or bugs to report - please do not hesitate to do so. I want to make this app as user-friendly and bug-free as possible.
Also - to whomever it may concern - no AI coding agents were used to produce this code, and no AI assistance was relied on. This code is my own creation, problem solving, and - most notably - unnecessary over-complication.